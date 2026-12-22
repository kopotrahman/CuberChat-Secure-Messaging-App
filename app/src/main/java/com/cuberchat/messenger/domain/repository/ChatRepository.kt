package com.cuberchat.messenger.domain.repository

import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.domain.model.Draft
import kotlinx.coroutines.flow.Flow

/**
 * Conversations and messages of the open vault. The encrypted local database is
 * the single source of truth; every query hides expired messages.
 */
interface ChatRepository {
    fun observeConversations(): Flow<List<ConversationSummary>>

    fun observeMessages(peerId: String): Flow<List<ChatMessage>>

    /** Disappearing-message timer for the conversation with [peerId], in seconds (0 = off). */
    fun observeTimer(peerId: String): Flow<Long>

    /** Stores the message locally, then delivers it. Failures leave it in FAILED state. */
    suspend fun send(peerId: String, draft: Draft)

    /** The bytes of a photo or voice message; null if it has none or has expired. */
    suspend fun attachment(messageId: String): ByteArray?

    suspend fun retry(messageId: String)

    suspend fun setTimer(peerId: String, seconds: Long)

    /** Marks received messages as read and sends read receipts. */
    suspend fun markRead(peerId: String)
}
