package com.cuberchat.messenger.domain.transport

import com.cuberchat.messenger.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow

/**
 * Moves messages between devices. Callers deal in plaintext [MessageContent];
 * implementations decide how it is protected on the wire (HPKE ciphertext).
 */
interface MessageTransport {
    /** Suspends until the server acknowledges the write ("sent"). */
    suspend fun send(message: OutgoingMessage)

    /** Messages addressed to [selfId] still waiting on the server. */
    fun incoming(selfId: String): Flow<List<IncomingMessage>>

    /** Removes a message from the server once it is stored locally. */
    suspend fun deleteFromServer(conversationId: String, messageId: String)

    suspend fun sendReceipt(receipt: Receipt)

    /** Receipts for messages that [selfId] sent. */
    fun receipts(selfId: String): Flow<List<Receipt>>

    suspend fun deleteReceipt(receipt: Receipt)
}

data class OutgoingMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val recipientId: String,
    val content: MessageContent,
)

sealed interface IncomingMessage {
    val id: String
    val conversationId: String
    val senderId: String

    data class Decrypted(
        override val id: String,
        override val conversationId: String,
        override val senderId: String,
        val sentAt: Long,
        val content: MessageContent,
    ) : IncomingMessage

    /** Could not be decrypted (wrong key, tampering, unknown format). */
    data class Undecryptable(
        override val id: String,
        override val conversationId: String,
        override val senderId: String,
    ) : IncomingMessage
}

data class Receipt(
    val conversationId: String,
    val messageId: String,
    /** The original message's sender, who receives this receipt. */
    val senderId: String,
    val recipientId: String,
    val status: MessageStatus,
)
