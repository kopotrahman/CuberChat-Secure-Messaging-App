package com.cuberchat.messenger.crypto

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

/**
 * A 60-digit number (12 blocks of 5) that two users compare out of band.
 * It changes whenever either party's identity key changes.
 *
 * Both sides compute the same value: the parties are ordered by UID first.
 */
object SafetyNumber {
    private const val DOMAIN = "cuberchat.safety.v1"
    const val BLOCKS = 12
    private const val BLOCK_BYTES = 5
    private const val BLOCK_MODULUS = 100_000L

    fun compute(uidA: String, keyA: ByteArray, uidB: String, keyB: ByteArray): List<String> {
        val parties = listOf(uidA to keyA, uidB to keyB).sortedBy { it.first }
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeUTF(DOMAIN)
            for ((uid, key) in parties) {
                out.writeUTF(uid)
                out.writeInt(key.size)
                out.write(key)
            }
        }
        val digest = MessageDigest.getInstance("SHA-512").digest(buffer.toByteArray())
        return List(BLOCKS) { block ->
            var value = 0L
            for (i in 0 until BLOCK_BYTES) {
                value = (value shl 8) or (digest[block * BLOCK_BYTES + i].toLong() and 0xFF)
            }
            (value % BLOCK_MODULUS).toString().padStart(5, '0')
        }
    }
}
