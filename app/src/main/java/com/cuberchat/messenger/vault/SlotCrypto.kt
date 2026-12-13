package com.cuberchat.messenger.vault

import com.google.crypto.tink.subtle.AesGcmJce
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Seals a [SlotPayload] under a key-encryption key (KEK) derived from a PIN:
 * PBKDF2WithHmacSHA256 (random 16-byte salt) -> AES-256-GCM (Tink).
 *
 * Every slot has the same size and layout whether it belongs to the real vault,
 * the decoy vault, or an unused decoy sealed under a random KEK.
 */
class SlotCrypto(
    private val iterations: Int = PBKDF2_ITERATIONS,
    private val random: SecureRandom = SecureRandom(),
) {
    init {
        require(iterations >= 1) { "iterations must be positive" }
    }

    fun sealWithPin(pin: String, payload: SlotPayload): VaultSlot {
        val salt = randomBytes(SALT_BYTES)
        val kek = deriveKek(pin, salt)
        return try {
            VaultSlot(salt, AesGcmJce(kek).encrypt(payload.encode(), AAD))
        } finally {
            kek.fill(0)
        }
    }

    /** Used when no duress PIN is set: nobody can ever open this slot, but it looks like any other. */
    fun sealWithRandomKek(payload: SlotPayload): VaultSlot {
        val kek = randomBytes(KEK_BYTES)
        return try {
            VaultSlot(randomBytes(SALT_BYTES), AesGcmJce(kek).encrypt(payload.encode(), AAD))
        } finally {
            kek.fill(0)
        }
    }

    /** Returns the payload if [pin] opens [slot], otherwise null. Always runs the full KDF. */
    fun open(pin: String, slot: VaultSlot): SlotPayload? {
        val kek = deriveKek(pin, slot.salt)
        return try {
            SlotPayload.decode(AesGcmJce(kek).decrypt(slot.sealed, AAD))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            kek.fill(0)
        }
    }

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)

    private fun deriveKek(pin: String, salt: ByteArray): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEK_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    companion object {
        /** OWASP 2023 minimum for PBKDF2-HMAC-SHA256. */
        const val PBKDF2_ITERATIONS = 310_000
        const val SALT_BYTES = 16
        const val KEK_BYTES = 32
        private val AAD = "cuberchat.vault.slot.v1".toByteArray()
    }
}
