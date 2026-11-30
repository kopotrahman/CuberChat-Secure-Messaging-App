package com.cuberchat.messenger.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotCryptoTest {

    private val crypto = SlotCrypto(iterations = 1_000)
    private val payload = SlotPayload(isDecoy = false, fileIndex = 1, dbKey = ByteArray(32) { it.toByte() })

    @Test
    fun `correct PIN opens the slot`() {
        val opened = crypto.open("123456", crypto.sealWithPin("123456", payload))!!
        assertEquals(payload.fileIndex, opened.fileIndex)
        assertEquals(payload.isDecoy, opened.isDecoy)
        assertArrayEquals(payload.dbKey, opened.dbKey)
    }

    @Test
    fun `wrong PIN does not open the slot`() {
        assertNull(crypto.open("654321", crypto.sealWithPin("123456", payload)))
    }

    @Test
    fun `tampered slot does not open`() {
        val slot = crypto.sealWithPin("123456", payload)
        slot.sealed[20] = (slot.sealed[20].toInt() xor 1).toByte()
        assertNull(crypto.open("123456", slot))
    }

    @Test
    fun `random-KEK slot is indistinguishable in shape and opens with no PIN`() {
        val pinSlot = crypto.sealWithPin("123456", payload)
        val randomSlot = crypto.sealWithRandomKek(SlotPayload(true, 0, ByteArray(32)))
        assertEquals(pinSlot.salt.size, randomSlot.salt.size)
        assertEquals(pinSlot.sealed.size, randomSlot.sealed.size)
        listOf("000000", "123456", "999999").forEach { assertNull(crypto.open(it, randomSlot)) }
    }

    @Test
    fun `sealed slot does not contain the database key`() {
        val slot = crypto.sealWithPin("123456", payload)
        val bytes = (slot.salt + slot.sealed).toList()
        assertTrue(java.util.Collections.indexOfSubList(bytes, payload.dbKey.toList()) < 0)
    }

    @Test
    fun `metadata round trips`() {
        val metadata = VaultMetadata(listOf(crypto.sealWithPin("1", payload), crypto.sealWithRandomKek(payload)))
        val decoded = VaultMetadata.decode(metadata.encode())
        assertArrayEquals(metadata.encode(), decoded.encode())
    }
}
