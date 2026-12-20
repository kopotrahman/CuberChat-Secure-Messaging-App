package com.cuberchat.messenger.data.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxFingerprintsTest {

    @Test
    fun `everything is new the first time`() {
        val update = InboxFingerprints.update(emptySet(), listOf("m1", "m2"))
        assertEquals(setOf("m1", "m2"), update.newIds)
        assertEquals(2, update.remembered.size)
    }

    @Test
    fun `already notified messages do not notify again`() {
        val first = InboxFingerprints.update(emptySet(), listOf("m1"))
        val second = InboxFingerprints.update(first.remembered, listOf("m1"))
        assertTrue(second.newIds.isEmpty())
    }

    @Test
    fun `only the newly arrived message counts as new`() {
        val first = InboxFingerprints.update(emptySet(), listOf("m1"))
        val second = InboxFingerprints.update(first.remembered, listOf("m1", "m2"))
        assertEquals(setOf("m2"), second.newIds)
    }

    @Test
    fun `fetched messages are forgotten, so the set never grows unbounded`() {
        val first = InboxFingerprints.update(emptySet(), listOf("m1", "m2"))
        val second = InboxFingerprints.update(first.remembered, emptyList())
        assertTrue(second.remembered.isEmpty())
    }

    @Test
    fun `fingerprints do not contain the message id`() {
        val fingerprint = InboxFingerprints.of("3f2c9a7e-message-id")
        assertEquals(16, fingerprint.length)
        assertFalse(fingerprint.contains("message"))
        assertEquals(fingerprint, InboxFingerprints.of("3f2c9a7e-message-id"))
    }
}
