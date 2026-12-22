package com.cuberchat.messenger.data.sync

import com.cuberchat.messenger.crypto.CryptoService
import com.cuberchat.messenger.data.chat.toStored
import com.cuberchat.messenger.data.contacts.FirestoreContactsRemote
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.ConversationEntity
import com.cuberchat.messenger.data.local.LocalWriter
import com.cuberchat.messenger.data.local.MessageEntity
import com.cuberchat.messenger.data.push.PushTokenRegistrar
import com.cuberchat.messenger.data.user.VaultProfileRepository
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.DisappearingTimer
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.domain.transport.IncomingMessage
import com.cuberchat.messenger.domain.transport.MessageContent
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.domain.transport.Receipt
import com.cuberchat.messenger.vault.VaultManager
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Mirrors the server into the encrypted local database while the REAL vault is
 * open. Nothing runs while locked or in the decoy vault: incoming ciphertext
 * waits on the server until the real vault is unlocked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SyncEngine @Inject constructor(
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val transport: MessageTransport,
    private val users: UserRepository,
    private val contactsRemote: FirestoreContactsRemote,
    private val crypto: CryptoService,
    private val pushTokens: PushTokenRegistrar,
    private val ownProfile: VaultProfileRepository,
    private val writer: LocalWriter,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(vault.session, auth.currentUserId) { session, uid ->
                if (session != null && !session.isDecoy && uid != null) session.database to uid else null
            }
                .distinctUntilChanged()
                .collectLatest { target -> target?.let { (db, uid) -> sync(db, uid) } }
        }
    }

    private suspend fun sync(db: AppDatabase, uid: String) = coroutineScope {
        db.messageDao().failInterruptedSends()
        launch { runCatching { publishIdentityKey(uid) }.onFailure { log("Key publish", it) } }
        launch { runCatching { pushTokens.registerCurrentToken(uid) }.onFailure { log("Token register", it) } }
        launch { transport.incoming(uid).resilient().collect { batch -> batch.forEach { receive(db, uid, it) } } }
        launch { transport.receipts(uid).resilient().collect { batch -> batch.forEach { applyReceipt(db, it) } } }
        launch { runCatching { ownProfile.pull(db, uid) }.onFailure { log("Own profile", it) } }
        launch {
            db.contactDao().allUids().forEach { refreshProfile(db, it) }
            combine(contactsRemote.observe(uid), db.messageDao().observeRepliedPeers(), ::Pair).resilient()
                .collect { (list, repliedTo) ->
                    list.forEach { addContact(db, it.uid, it.email, it.displayName) }
                    (repliedTo - list.map { it.uid }.toSet()).forEach { addToServerList(db, uid, it) }
                }
        }
    }

    /**
     * Someone who wrote first becomes a full contact once this user answers.
     * Only people on this list may see the user's active status.
     */
    private suspend fun addToServerList(db: AppDatabase, selfId: String, peerId: String) {
        val contact = db.contactDao().get(peerId)?.takeIf { it.email.isNotEmpty() } ?: return
        runCatching { contactsRemote.add(selfId, UserProfile(contact.uid, contact.email, contact.displayName)) }
            .onFailure { log("Contact list", it) }
    }

    private suspend fun publishIdentityKey(uid: String) {
        val local = Base64.getEncoder().encodeToString(crypto.ownPublicKey())
        if (users.getPublicKey(uid) != local) users.publishPublicKey(uid, local)
    }

    private suspend fun receive(db: AppDatabase, selfId: String, message: IncomingMessage) {
        runCatching {
            ensureSender(db, message.senderId)
            db.conversationDao().insertIfAbsent(ConversationEntity(message.conversationId, message.senderId, 0))
            when (message) {
                is IncomingMessage.Decrypted -> storeDecrypted(db, selfId, message)
                is IncomingMessage.Undecryptable ->
                    writer.addSystemEvent(message.senderId, SystemEvents.UNDECRYPTABLE, id = message.id)
            }
            // Stored locally: the server copy is no longer needed.
            transport.deleteFromServer(message.conversationId, message.id)
        }.onFailure { log("Receive", it) }
    }

    private suspend fun storeDecrypted(db: AppDatabase, selfId: String, message: IncomingMessage.Decrypted) {
        when (val content = message.content) {
            is MessageContent.TimerChange -> if (DisappearingTimer.isValid(content.seconds)) {
                db.conversationDao().setTimer(message.conversationId, content.seconds)
                writer.addSystemEvent(message.senderId, SystemEvents.timerSetByPeer(content.seconds), id = message.id)
            }
            else -> {
                val body = runCatching { content.toStored() }.getOrNull()
                if (body == null) {
                    writer.addSystemEvent(message.senderId, SystemEvents.UNDECRYPTABLE, id = message.id)
                    return
                }
                val now = clock.now()
                db.messageDao().insertWithAttachment(
                    MessageEntity(
                        id = message.id,
                        conversationId = message.conversationId,
                        senderId = message.senderId,
                        outgoing = false,
                        kind = body.kind,
                        text = body.text,
                        sentAt = message.sentAt,
                        status = MessageStatus.DELIVERED,
                        // Timer starts on arrival, so an offline recipient still sees the message.
                        expiresAt = content.timerSeconds.takeIf { it > 0 }?.let { now + it * 1000 },
                        expiresInSeconds = content.timerSeconds,
                    ),
                    body.data,
                )
                runCatching {
                    transport.sendReceipt(Receipt(message.conversationId, message.id, message.senderId, selfId, MessageStatus.DELIVERED))
                }.onFailure { log("Delivered receipt", it) }
            }
        }
    }

    private suspend fun applyReceipt(db: AppDatabase, receipt: Receipt) {
        runCatching {
            val local = db.messageDao().get(receipt.messageId, clock.now())
            if (local != null && local.outgoing && receipt.status.rank > local.status.rank) {
                db.messageDao().setStatus(local.id, receipt.status)
            }
            if (receipt.status == MessageStatus.READ) transport.deleteReceipt(receipt)
        }.onFailure { log("Receipt", it) }
    }

    /** Unknown senders become contacts so their conversation can be shown. */
    private suspend fun ensureSender(db: AppDatabase, senderId: String) {
        if (db.contactDao().get(senderId) != null) return
        addContact(db, senderId, email = "", displayName = "Unknown")
    }

    /** The given name may be outdated (contact lists keep a copy), so a new contact's profile is fetched. */
    private suspend fun addContact(db: AppDatabase, uid: String, email: String, displayName: String) {
        val row = db.contactDao().insertIfAbsent(ContactEntity(uid, email, displayName, publicKey = null, verified = false))
        if (row != -1L) refreshProfile(db, uid)
    }

    private suspend fun refreshProfile(db: AppDatabase, uid: String) {
        runCatching {
            users.getProfile(uid)?.let { db.contactDao().updateProfile(uid, it.email, it.displayName, it.about, it.photo) }
        }.onFailure { log("Contact profile", it) }
    }

    private fun <T> Flow<T>.resilient(): Flow<T> = retryWhen { cause, attempt ->
        log("Listener", cause)
        delay(min(MAX_BACKOFF_MS, 1_000L shl attempt.toInt().coerceAtMost(5)))
        true
    }

    private fun log(what: String, error: Throwable) = Timber.w("%s failed: %s", what, error.javaClass.simpleName)

    private companion object {
        const val MAX_BACKOFF_MS = 30_000L
    }
}
