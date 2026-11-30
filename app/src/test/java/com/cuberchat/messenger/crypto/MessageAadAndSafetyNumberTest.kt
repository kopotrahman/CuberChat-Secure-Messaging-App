package com.cuberchat.messenger.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageAadAndSafetyNumberTest {

    @Test
    fun `aad is unambiguous across field boundaries`() {
        val a = MessageAad.of("ab", "c", "d")
        val b = MessageAad.of("a", "bc", "d")
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `aad is deterministic`() {
        assertTrue(MessageAad.of("c", "m", "s").contentEquals(MessageAad.of("c", "m", "s")))
    }

    private val keyA = byteArrayOf(1, 2, 3, 4)
    private val keyB = byteArrayOf(9, 8, 7, 6)

    @Test
    fun `safety number is the same for both parties`() {
        assertEquals(SafetyNumber.compute("alice", keyA, "bob", keyB), SafetyNumber.compute("bob", keyB, "alice", keyA))
    }

    @Test
    fun `safety number has twelve five-digit blocks`() {
        val blocks = SafetyNumber.compute("alice", keyA, "bob", keyB)
        assertEquals(SafetyNumber.BLOCKS, blocks.size)
        assertTrue(blocks.all { it.length == 5 && it.all(Char::isDigit) })
    }

    @Test
    fun `safety number changes when either key changes`() {
        val original = SafetyNumber.compute("alice", keyA, "bob", keyB)
        assertNotEquals(original, SafetyNumber.compute("alice", byteArrayOf(1, 2, 3, 5), "bob", keyB))
        assertNotEquals(original, SafetyNumber.compute("alice", keyA, "bob", byteArrayOf(9, 8, 7, 7)))
    }
}
