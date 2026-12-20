package com.cuberchat.messenger.domain

import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.domain.transport.MessageContent
import com.cuberchat.messenger.domain.validation.InputValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainLogicTest {

    @Test
    fun `conversation id is symmetric and canonical`() {
        assertEquals(ConversationIds.forPair("bob", "alice"), ConversationIds.forPair("alice", "bob"))
        assertEquals("alice_bob", ConversationIds.forPair("bob", "alice"))
        assertEquals(listOf("alice", "bob"), ConversationIds.participants("alice_bob"))
    }

    @Test
    fun `conversation id rejects invalid pairs`() {
        assertThrows(IllegalArgumentException::class.java) { ConversationIds.forPair("a", "a") }
        assertThrows(IllegalArgumentException::class.java) { ConversationIds.forPair("a_b", "c") }
        assertThrows(IllegalArgumentException::class.java) { ConversationIds.participants("bob_alice") }
    }

    @Test
    fun `input validation`() {
        assertTrue(InputValidator.isValidEmail(" Alice@Example.com "))
        assertFalse(InputValidator.isValidEmail("alice@"))
        assertEquals("alice@example.com", InputValidator.normalizeEmail(" Alice@Example.com "))
        assertFalse(InputValidator.isValidPassword("short"))
        assertFalse(InputValidator.isValidMessage("   "))
        assertFalse(InputValidator.isValidMessage("x".repeat(InputValidator.MAX_MESSAGE_LENGTH + 1)))
    }

    @Test
    fun `message content round trips and keeps control messages distinct`() {
        val text = MessageContent.Text("hi", expiresInSeconds = 300)
        val timer = MessageContent.TimerChange(3600)
        assertEquals(text, MessageContent.decode(MessageContent.encode(text)))
        assertEquals(timer, MessageContent.decode(MessageContent.encode(timer)))
    }

    @Test
    fun `status rank only moves forward`() {
        assertTrue(MessageStatus.READ.rank > MessageStatus.DELIVERED.rank)
        assertTrue(MessageStatus.DELIVERED.rank > MessageStatus.SENT.rank)
        assertTrue(MessageStatus.SENT.rank > MessageStatus.PENDING.rank)
    }

    @Test
    fun `system events parse`() {
        assertEquals(SystemEvents.Event.TimerChanged(300, byMe = true), SystemEvents.parse(SystemEvents.timerSetByMe(300)))
        assertEquals(SystemEvents.Event.TimerChanged(0, byMe = false), SystemEvents.parse(SystemEvents.timerSetByPeer(0)))
        assertEquals(SystemEvents.Event.KeyChanged, SystemEvents.parse(SystemEvents.KEY_CHANGED))
        assertEquals(SystemEvents.Event.Unknown, SystemEvents.parse("garbage"))
    }

    @Test
    fun `call records parse`() {
        assertEquals(
            SystemEvents.Event.Call(video = true, outgoing = true, durationSeconds = 151),
            SystemEvents.parse(SystemEvents.call(video = true, outgoing = true, durationSeconds = 151)),
        )
        assertEquals(
            SystemEvents.Event.Call(video = false, outgoing = false, durationSeconds = null),
            SystemEvents.parse(SystemEvents.call(video = false, outgoing = false, durationSeconds = null)),
        )
        assertEquals(SystemEvents.Event.Unknown, SystemEvents.parse("call:x:o:5"))
        assertEquals(SystemEvents.Event.Unknown, SystemEvents.parse("call:v:o:abc"))
        assertEquals(SystemEvents.Event.Unknown, SystemEvents.parse("call:v:o"))
    }

    @Test
    fun `call durations format like a phone`() {
        assertEquals("0:00", com.cuberchat.messenger.ui.common.formatCallDuration(0))
        assertEquals("0:42", com.cuberchat.messenger.ui.common.formatCallDuration(42))
        assertEquals("12:05", com.cuberchat.messenger.ui.common.formatCallDuration(725))
        assertEquals("1:02:09", com.cuberchat.messenger.ui.common.formatCallDuration(3729))
    }
}
