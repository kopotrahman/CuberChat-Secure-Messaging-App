package com.cuberchat.messenger.data.chat

import com.cuberchat.messenger.domain.model.AttachmentLimits
import com.cuberchat.messenger.domain.model.Draft
import com.cuberchat.messenger.domain.model.GeoPoint
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.transport.MessageContent
import java.util.Base64
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StoredContentTest {

    /** Sender's draft -> wire JSON -> receiver's row. */
    private fun roundTrip(draft: Draft): StoredContent {
        val wire = MessageContent.encode(draft.toStored().toMessageContent(expiresInSeconds = 30))
        val received = MessageContent.decode(wire)
        assertEquals(30L, received.timerSeconds)
        return checkNotNull(received.toStored())
    }

    @Test
    fun `every kind of message arrives as it was sent`() {
        val bytes = Random(1).nextBytes(5_000)

        assertEquals("hi", roundTrip(Draft.Text("hi")).text)
        val photo = roundTrip(Draft.Photo(bytes))
        assertEquals(MessageKind.PHOTO, photo.kind)
        assertArrayEquals(bytes, photo.data)
        val voice = roundTrip(Draft.Voice(bytes, 4_200))
        assertEquals(MessageKind.VOICE to "4200", voice.kind to voice.text)
        assertArrayEquals(bytes, voice.data)
        val place = roundTrip(Draft.Location(GeoPoint(23.8103, 90.4125)))
        assertEquals(GeoPoint(23.8103, 90.4125), GeoPoint.parse(place.text))
        assertNull(MessageContent.TimerChange(30).toStored())
    }

    @Test
    fun `unusable content from another phone is refused`() {
        val huge = Base64.getEncoder().encodeToString(ByteArray(AttachmentLimits.MAX_BYTES + 1))
        listOf(
            MessageContent.Photo(huge),
            MessageContent.Photo(""),
            MessageContent.Voice("%%%", 1_000),
            MessageContent.Location(120.0, 0.0),
        ).forEach { content -> assertThrows(IllegalArgumentException::class.java) { content.toStored() } }
    }

    @Test
    fun `the largest attachment fits the limit in the Firestore rules once encrypted`() {
        val json = MessageContent.encode(Draft.Photo(ByteArray(AttachmentLimits.MAX_BYTES)).toStored().toMessageContent(604_800))
        val hpkeOverhead = 128
        val payload = (json.length + hpkeOverhead + 2) / 3 * 4
        assertTrue("payload is $payload characters", payload <= 900_000)
    }
}
