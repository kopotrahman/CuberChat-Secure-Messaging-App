package com.cuberchat.messenger.data.local

import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.ConversationIds
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Small, shared writes against the open vault. */
@Singleton
class LocalWriter @Inject constructor(
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val clock: Clock,
) {
    fun selfId(): String = auth.currentUserIdOrNull() ?: throw DomainError.PermissionDenied()

    fun conversationIdWith(peerId: String): String = ConversationIds.forPair(selfId(), peerId)

    /** @return the conversation, created with the timer off if it did not exist. */
    suspend fun ensureConversation(peerId: String): ConversationEntity {
        val dao = vault.requireDatabase().conversationDao()
        val id = conversationIdWith(peerId)
        dao.insertIfAbsent(ConversationEntity(id, peerId, timerSeconds = 0))
        return checkNotNull(dao.get(id))
    }

    suspend fun addSystemEvent(peerId: String, code: String, id: String = UUID.randomUUID().toString()) {
        val conversation = ensureConversation(peerId)
        vault.requireDatabase().messageDao().insert(
            MessageEntity(
                id = id,
                conversationId = conversation.id,
                senderId = peerId,
                outgoing = false,
                kind = MessageKind.SYSTEM,
                text = code,
                sentAt = clock.now(),
                status = MessageStatus.READ,
                expiresAt = null,
                expiresInSeconds = 0,
            ),
        )
    }
}
