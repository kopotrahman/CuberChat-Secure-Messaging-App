package com.cuberchat.messenger.data.call

import com.cuberchat.messenger.crypto.CallAad
import com.cuberchat.messenger.crypto.CryptoService
import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import com.cuberchat.messenger.domain.call.CallSignal
import java.util.Base64
import javax.inject.Inject

/**
 * Encrypts call signaling to the peer's identity key with the same HPKE suite
 * as messages. Associated data = callId + part + senderId (see [CallAad]).
 */
class CallSignalCodec @Inject constructor(
    private val crypto: CryptoService,
    private val keys: PublicKeyDirectory,
) {
    /** @throws com.cuberchat.messenger.domain.model.DomainError.RecipientKeyMissing if the peer has no key. */
    suspend fun seal(signal: CallSignal, callId: String, part: String, senderId: String, recipientId: String): String =
        sealWithKey(signal, callId, part, senderId, keys.publicKeyFor(recipientId))

    fun sealWithKey(signal: CallSignal, callId: String, part: String, senderId: String, recipientKey: ByteArray): String {
        val plaintext = CallSignal.encode(signal).toByteArray(Charsets.UTF_8)
        val ciphertext = crypto.encrypt(plaintext, recipientKey, CallAad.of(callId, part, senderId))
        return Base64.getEncoder().encodeToString(ciphertext)
    }

    /** @throws java.security.GeneralSecurityException if the payload is not authentic for this call, part and sender. */
    fun open(payload: String, callId: String, part: String, senderId: String): CallSignal {
        val plaintext = crypto.decrypt(Base64.getDecoder().decode(payload), CallAad.of(callId, part, senderId))
        return CallSignal.decode(String(plaintext, Charsets.UTF_8))
    }

    companion object {
        const val SCHEME = "hpke-x25519-aes256gcm-call-v1"
    }
}
