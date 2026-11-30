package com.cuberchat.messenger.data.transport

import com.cuberchat.messenger.crypto.CryptoService
import com.cuberchat.messenger.crypto.MessageAad
import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import java.util.Base64
import javax.inject.Inject

/**
 * Encrypts message bodies to the recipient's identity key with HPKE.
 * Associated data = conversationId + messageId + senderId (see [MessageAad]).
 */
class HpkePayloadCodec @Inject constructor(
    private val crypto: CryptoService,
    private val keys: PublicKeyDirectory,
) : PayloadCodec {
    override val scheme: String = SCHEME

    override suspend fun encode(plaintext: String, context: EnvelopeContext): String {
        val recipientKey = keys.publicKeyFor(context.recipientId)
        val ciphertext = crypto.encrypt(plaintext.toByteArray(Charsets.UTF_8), recipientKey, context.aad())
        return Base64.getEncoder().encodeToString(ciphertext)
    }

    override suspend fun decode(payload: String, context: EnvelopeContext): String {
        val plaintext = crypto.decrypt(Base64.getDecoder().decode(payload), context.aad())
        return String(plaintext, Charsets.UTF_8)
    }

    private fun EnvelopeContext.aad() = MessageAad.of(conversationId, messageId, senderId)

    companion object {
        const val SCHEME = "hpke-x25519-aes256gcm-v1"
    }
}
