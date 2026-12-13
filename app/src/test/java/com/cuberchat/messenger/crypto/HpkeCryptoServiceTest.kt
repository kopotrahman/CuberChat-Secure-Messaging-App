package com.cuberchat.messenger.crypto

import com.google.crypto.tink.KeysetHandle
import java.security.GeneralSecurityException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HpkeCryptoServiceTest {

    private class InMemoryIdentity : IdentityKeyProvider {
        private val handle: KeysetHandle = HpkeCryptoService.generateKeyset()
        override fun keysetHandle() = handle
        override fun destroy() = Unit
    }

    private val alice = HpkeCryptoService(InMemoryIdentity())
    private val bob = HpkeCryptoService(InMemoryIdentity())
    private val carol = HpkeCryptoService(InMemoryIdentity())

    private val aad = MessageAad.of("conv_1", "msg-1", "alice")
    private val plaintext = "meet at 7, bring the documents".toByteArray()

    @Test
    fun `round trip restores the plaintext`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        assertArrayEquals(plaintext, bob.decrypt(ciphertext, aad))
    }

    @Test
    fun `ciphertext does not contain the plaintext`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        assertFalse(String(ciphertext, Charsets.ISO_8859_1).contains("documents"))
    }

    @Test
    fun `encrypting the same message twice gives different ciphertexts`() {
        val a = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        val b = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `tampered ciphertext fails`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        for (index in listOf(0, ciphertext.size / 2, ciphertext.size - 1)) {
            val tampered = ciphertext.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            assertThrows(GeneralSecurityException::class.java) { bob.decrypt(tampered, aad) }
        }
    }

    @Test
    fun `truncated ciphertext fails`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        assertThrows(GeneralSecurityException::class.java) { bob.decrypt(ciphertext.copyOf(ciphertext.size - 1), aad) }
    }

    @Test
    fun `wrong associated data fails`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        val wrong = listOf(
            MessageAad.of("conv_2", "msg-1", "alice"),
            MessageAad.of("conv_1", "msg-2", "alice"),
            MessageAad.of("conv_1", "msg-1", "mallory"),
        )
        wrong.forEach { badAad ->
            assertThrows(GeneralSecurityException::class.java) { bob.decrypt(ciphertext, badAad) }
        }
    }

    @Test
    fun `wrong recipient fails`() {
        val ciphertext = alice.encrypt(plaintext, bob.ownPublicKey(), aad)
        assertThrows(GeneralSecurityException::class.java) { carol.decrypt(ciphertext, aad) }
        // The sender cannot decrypt what it sent to someone else either.
        assertThrows(GeneralSecurityException::class.java) { alice.decrypt(ciphertext, aad) }
    }

    @Test
    fun `malformed recipient key fails`() {
        assertThrows(GeneralSecurityException::class.java) { alice.encrypt(plaintext, byteArrayOf(1, 2, 3), aad) }
    }

    @Test
    fun `public key contains no private material and differs per identity`() {
        assertNotEquals(alice.ownPublicKey().toList(), bob.ownPublicKey().toList())
        // A parsed public keyset cannot decrypt.
        val publicOnly = com.google.crypto.tink.TinkProtoKeysetFormat.parseKeysetWithoutSecret(bob.ownPublicKey())
        assertThrows(GeneralSecurityException::class.java) {
            publicOnly.getPrimitive(
                com.google.crypto.tink.RegistryConfiguration.get(),
                com.google.crypto.tink.HybridDecrypt::class.java,
            )
        }
    }
}
