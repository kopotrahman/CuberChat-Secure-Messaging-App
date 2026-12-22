package com.cuberchat.messenger.data.chat

import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.LocalWriter
import com.cuberchat.messenger.data.local.MessageEntity
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.data.local.requireSession
import com.cuberchat.messenger.data.local.ticker
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.domain.model.DisappearingTimer
import com.cuberchat.messenger.domain.model.Draft
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.domain.repository.ChatRepository
import com.cuberchat.messenger.domain.transport.MessageContent
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.domain.transport.OutgoingMessage
import com.cuberchat.messenger.domain.transport.Receipt
import com.cuberchat.messenger.vault.VaultManager
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Room is the source of truth. The real vault delivers through [MessageTransport];
 * the decoy vault keeps everything local and simulates delivery so it behaves
 * like the real app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LocalChatRepository @Inject constructor(
    private val vault: VaultManager,
    private val transport: MessageTransport,
    private val keys: PublicKeyDirectory,
    private val writer: LocalWriter,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) : ChatRepository {

    override fun observeConversations(): Flow<List<ConversationSummary>> = vault.databaseFlow(emptyList()) { db ->
        clock.ticker(LIST_TICK_MS).flatMapLatest { now -> db.conversationDao().observeSummaries(now) }
            .map { rows ->
                rows.map {
                    ConversationSummary(
                        conversationId = it.id,
                        peerId = it.peerId,
                        peerName = it.peerName ?: PublicKeyDirectory.UNKNOWN_NAME,
                        peerVerified = it.peerVerified ?: false,
                        peerPhoto = it.peerPhoto,
                        lastActivityAt = it.lastActivityAt,
                        unreadCount = it.unreadCount,
                        timerSeconds = it.timerSeconds,
                    )
                }
            }
            .distinctUntilChanged()
    }

    override fun observeMessages(peerId: String): Flow<List<ChatMessage>> = vault.databaseFlow(emptyList()) { db ->
        val conversationId = writer.conversationIdWith(peerId)
        clock.ticker(CHAT_TICK_MS).flatMapLatest { now -> db.messageDao().observeConversation(conversationId, now) }
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
    }

    override fun observeTimer(peerId: String): Flow<Long> = vault.databaseFlow(0L) { db ->
        db.conversationDao().observeTimer(writer.conversationIdWith(peerId)).map { it ?: 0L }
    }

    override suspend fun send(peerId: String, draft: Draft) {
        val db = vault.requireSession().database
        val content = draft.toStored()
        val conversation = writer.ensureConversation(peerId)
        val now = clock.now()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversation.id,
            senderId = writer.selfId(),
            outgoing = true,
            kind = content.kind,
            text = content.text,
            sentAt = now,
            status = MessageStatus.PENDING,
            expiresAt = conversation.timerSeconds.takeIf { it > 0 }?.let { now + it * 1000 },
            expiresInSeconds = conversation.timerSeconds,
        )
        db.messageDao().insertWithAttachment(message, content.data)
        deliver(db, peerId, message)
    }

    override suspend fun attachment(messageId: String): ByteArray? =
        vault.requireSession().database.messageDao().attachment(messageId, clock.now())

    override suspend fun retry(messageId: String) {
        val db = vault.requireSession().database
        val message = db.messageDao().get(messageId, clock.now()) ?: return
        if (message.status != MessageStatus.FAILED || !message.outgoing) return
        db.messageDao().setStatus(messageId, MessageStatus.PENDING)
        val peerId = db.conversationDao().get(message.conversationId)?.peerId ?: return
        deliver(db, peerId, message)
    }

    override suspend fun setTimer(peerId: String, seconds: Long) {
        require(DisappearingTimer.isValid(seconds)) { "Unsupported timer" }
        val session = vault.requireSession()
        val conversation = writer.ensureConversation(peerId)
        session.database.conversationDao().setTimer(conversation.id, seconds)
        writer.addSystemEvent(peerId, SystemEvents.timerSetByMe(seconds))
        if (!session.isDecoy) {
            transport.send(
                OutgoingMessage(UUID.randomUUID().toString(), conversation.id, writer.selfId(), peerId, MessageContent.TimerChange(seconds)),
            )
        }
    }

    override suspend fun markRead(peerId: String) {
        val session = vault.requireSession()
        val conversationId = writer.conversationIdWith(peerId)
        val dao = session.database.messageDao()
        val ids = dao.unreadIncomingIds(conversationId, clock.now())
        if (ids.isEmpty()) return
        dao.markRead(ids)
        if (session.isDecoy) return
        val selfId = writer.selfId()
        ids.forEach { id ->
            runCatching { transport.sendReceipt(Receipt(conversationId, id, peerId, selfId, MessageStatus.READ)) }
                .onFailure { Timber.w("Read receipt failed: %s", it.javaClass.simpleName) }
        }
    }

    private suspend fun deliver(db: AppDatabase, peerId: String, message: MessageEntity) {
        if (vault.requireSession().isDecoy) {
            simulateDecoyDelivery(db, message.id)
            return
        }
        try {
            val body = StoredContent(message.kind, message.text, db.messageDao().attachment(message.id, clock.now()))
            transport.send(
                OutgoingMessage(
                    id = message.id,
                    conversationId = message.conversationId,
                    senderId = message.senderId,
                    recipientId = peerId,
                    content = body.toMessageContent(message.expiresInSeconds),
                ),
            )
            db.messageDao().setStatus(message.id, MessageStatus.SENT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            db.messageDao().setStatus(message.id, MessageStatus.FAILED)
            throw e
        } finally {
            // Refresh in the background so a key change is noticed soon after sending.
            scope.launch { runCatching { keys.refresh(peerId) } }
        }
    }

    private fun simulateDecoyDelivery(db: AppDatabase, messageId: String) {
        scope.launch {
            delay(DECOY_SENT_DELAY_MS)
            runCatching { db.messageDao().setStatus(messageId, MessageStatus.SENT) }
            delay(DECOY_DELIVERED_DELAY_MS)
            runCatching { db.messageDao().setStatus(messageId, MessageStatus.DELIVERED) }
        }
    }

    private companion object {
        const val CHAT_TICK_MS = 1_000L
        const val LIST_TICK_MS = 5_000L
        const val DECOY_SENT_DELAY_MS = 400L
        const val DECOY_DELIVERED_DELAY_MS = 1_600L
    }
}

internal fun MessageEntity.toDomain() = ChatMessage(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    isOutgoing = outgoing,
    kind = kind,
    text = text,
    sentAt = sentAt,
    status = status,
    expiresAt = expiresAt,
)
