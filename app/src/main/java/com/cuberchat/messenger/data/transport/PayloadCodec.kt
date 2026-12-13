package com.cuberchat.messenger.data.transport

/**
 * Turns message plaintext into the string stored in a message document's
 * `payload` field, and back. [HpkePayloadCodec] is the production codec.
 */
interface PayloadCodec {
    /** Written to the `scheme` field so readers know how to decode `payload`. */
    val scheme: String

    suspend fun encode(plaintext: String, context: EnvelopeContext): String

    /** @throws java.security.GeneralSecurityException if the payload is not authentic. */
    suspend fun decode(payload: String, context: EnvelopeContext): String
}

/** Routing metadata that identifies one message; bound as associated data. */
data class EnvelopeContext(
    val conversationId: String,
    val messageId: String,
    val senderId: String,
    val recipientId: String,
)
