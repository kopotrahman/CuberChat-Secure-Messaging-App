package com.cuberchat.messenger.crypto

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Associated data bound to every message ciphertext:
 * conversationId + messageId + senderId.
 *
 * Each field is length-prefixed so that different field splits can never
 * produce the same bytes (e.g. "ab"+"c" vs "a"+"bc").
 */
object MessageAad {
    private const val DOMAIN = "cuberchat.msg.v1"

    fun of(conversationId: String, messageId: String, senderId: String): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            for (field in listOf(DOMAIN, conversationId, messageId, senderId)) {
                val bytes = field.toByteArray(Charsets.UTF_8)
                out.writeInt(bytes.size)
                out.write(bytes)
            }
        }
        return buffer.toByteArray()
    }
}
