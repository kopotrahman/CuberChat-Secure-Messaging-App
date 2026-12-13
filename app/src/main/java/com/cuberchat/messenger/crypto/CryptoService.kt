package com.cuberchat.messenger.crypto

/**
 * End-to-end message encryption. Implementations must use Tink only.
 *
 * All methods throw [java.security.GeneralSecurityException] on any failure
 * (malformed key, tampered ciphertext, wrong associated data, wrong recipient).
 */
interface CryptoService {
    /** This device's identity public key as a serialized Tink public keyset. */
    fun ownPublicKey(): ByteArray

    fun encrypt(plaintext: ByteArray, recipientPublicKey: ByteArray, associatedData: ByteArray): ByteArray

    fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray
}
