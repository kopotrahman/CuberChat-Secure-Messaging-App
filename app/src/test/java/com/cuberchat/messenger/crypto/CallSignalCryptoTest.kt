package com.cuberchat.messenger.crypto

import com.cuberchat.messenger.data.call.CallSignalCodec
import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import com.cuberchat.messenger.domain.call.CallSignal
import com.cuberchat.messenger.domain.call.CallSignalPart
import com.google.crypto.tink.KeysetHandle
import io.mockk.mockk
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Call signaling encryption: HPKE + [CallAad] binding, through [CallSignalCodec]. */
class CallSignalCryptoTest {

    private class InMemoryIdentity : IdentityKeyProvider {
        private val handle: KeysetHandle = HpkeCryptoService.generateKeyset()
        override fun keysetHandle() = handle
        override fun destroy() = Unit
    }

    private val aliceCrypto = HpkeCryptoService(InMemoryIdentity())
    private val bobCrypto = HpkeCryptoService(InMemoryIdentity())
    private val alice = CallSignalCodec(aliceCrypto, mockk<PublicKeyDirectory>())
    private val bob = CallSignalCodec(bobCrypto, mockk<PublicKeyDirectory>())

    private val offer = CallSignal.Offer(sdp = "v=0\r\na=fingerprint:sha-256 AB:CD:EF\r\n", video = true)

    private fun sealOfferToBob(callId: String = "call-1") =
        alice.sealWithKey(offer, callId, CallSignalPart.OFFER, "alice", bobCrypto.ownPublicKey())

    @Test
    fun `offer round trips to the callee`() {
        assertEquals(offer, bob.open(sealOfferToBob(), "call-1", CallSignalPart.OFFER, "alice"))
    }

    @Test
    fun `answer and ice candidates round trip`() {
        val answer = CallSignal.Answer("v=0\r\nanswer")
        val ice = CallSignal.Ice(sdpMid = "0", sdpMLineIndex = 0, candidate = "candidate:1 1 udp 2122260223 10.0.0.2 51000 typ host")
        val sealedAnswer = bob.sealWithKey(answer, "call-1", CallSignalPart.ANSWER, "bob", aliceCrypto.ownPublicKey())
        val sealedIce = bob.sealWithKey(ice, "call-1", CallSignalPart.ice("c1"), "bob", aliceCrypto.ownPublicKey())
        assertEquals(answer, alice.open(sealedAnswer, "call-1", CallSignalPart.ANSWER, "bob"))
        assertEquals(ice, alice.open(sealedIce, "call-1", CallSignalPart.ice("c1"), "bob"))
    }

    @Test
    fun `ciphertext hides the SDP and its DTLS fingerprint`() {
        val decoded = String(java.util.Base64.getDecoder().decode(sealOfferToBob()), Charsets.ISO_8859_1)
        assertFalse(decoded.contains("fingerprint"))
        assertFalse(decoded.contains("AB:CD:EF"))
    }

    @Test
    fun `an offer cannot be moved to another call`() {
        assertThrows(GeneralSecurityException::class.java) {
            bob.open(sealOfferToBob("call-1"), "call-2", CallSignalPart.OFFER, "alice")
        }
    }

    @Test
    fun `an offer cannot be replayed as an answer or a candidate`() {
        val sealed = sealOfferToBob()
        assertThrows(GeneralSecurityException::class.java) { bob.open(sealed, "call-1", CallSignalPart.ANSWER, "alice") }
        assertThrows(GeneralSecurityException::class.java) { bob.open(sealed, "call-1", CallSignalPart.ice("x"), "alice") }
    }

    @Test
    fun `a candidate cannot be swapped for another candidate`() {
        val ice = CallSignal.Ice("0", 0, "candidate:1")
        val sealed = alice.sealWithKey(ice, "call-1", CallSignalPart.ice("c1"), "alice", bobCrypto.ownPublicKey())
        assertThrows(GeneralSecurityException::class.java) { bob.open(sealed, "call-1", CallSignalPart.ice("c2"), "alice") }
    }

    @Test
    fun `an offer cannot be attributed to another sender`() {
        assertThrows(GeneralSecurityException::class.java) {
            bob.open(sealOfferToBob(), "call-1", CallSignalPart.OFFER, "mallory")
        }
    }

    @Test
    fun `only the intended recipient can open it`() {
        val carol = CallSignalCodec(HpkeCryptoService(InMemoryIdentity()), mockk<PublicKeyDirectory>())
        assertThrows(GeneralSecurityException::class.java) { carol.open(sealOfferToBob(), "call-1", CallSignalPart.OFFER, "alice") }
    }

    @Test
    fun `call and message associated data never collide`() {
        assertFalse(CallAad.of("a", "b", "c").contentEquals(MessageAad.of("a", "b", "c")))
    }

    @Test
    fun `call associated data is unambiguous across field splits`() {
        assertNotEquals(CallAad.of("ab", "c", "d").toList(), CallAad.of("a", "bc", "d").toList())
    }
}
