package com.cuberchat.messenger.crypto

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Associated data bound to every call-signaling ciphertext:
 * callId + part ("offer", "answer", "ice:<candidateId>") + senderId.
 *
 * A separate domain string from [MessageAad] means a call ciphertext can never
 * be accepted as a chat message or vice versa, and an offer cannot be replayed
 * as an answer or moved into another call.
 */
object CallAad {
    private const val DOMAIN = "cuberchat.call.v1"

    fun of(callId: String, part: String, senderId: String): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            for (field in listOf(DOMAIN, callId, part, senderId)) {
                val bytes = field.toByteArray(Charsets.UTF_8)
                out.writeInt(bytes.size)
                out.write(bytes)
            }
        }
        return buffer.toByteArray()
    }
}
