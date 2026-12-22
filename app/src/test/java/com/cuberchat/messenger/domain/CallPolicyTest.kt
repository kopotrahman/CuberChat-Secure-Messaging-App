package com.cuberchat.messenger.domain

import com.cuberchat.messenger.domain.call.CallDirection
import com.cuberchat.messenger.domain.call.CallEndReason
import com.cuberchat.messenger.domain.call.CallMedia
import com.cuberchat.messenger.domain.call.CallPhase
import com.cuberchat.messenger.domain.call.CallPolicy
import com.cuberchat.messenger.domain.call.CallSignal
import com.cuberchat.messenger.domain.call.CallState
import com.cuberchat.messenger.domain.call.RemoteCallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallPolicyTest {

    private fun state(direction: CallDirection, phase: CallPhase) =
        CallState("c1", "peer", "Peer", CallMedia.AUDIO, direction, phase)

    private val outgoingRinging = state(CallDirection.OUTGOING, CallPhase.RINGING)
    private val outgoingConnected = state(CallDirection.OUTGOING, CallPhase.CONNECTED)
    private val incomingRinging = state(CallDirection.INCOMING, CallPhase.RINGING)
    private val incomingConnected = state(CallDirection.INCOMING, CallPhase.CONNECTED)

    @Test
    fun `turning the camera on makes a voice call a video call on speaker`() {
        val video = outgoingConnected.withCameraOn()
        assertTrue(video.isVideo && video.cameraOn && video.speakerOn)
        // Already a video call: the user's own speaker choice is kept.
        assertFalse(video.copy(speakerOn = false, cameraOn = false).withCameraOn().speakerOn)
    }

    @Test
    fun `the other side's video never switches on this camera or speaker`() {
        val receiving = incomingConnected.withRemoteVideo(true)
        assertTrue(receiving.isVideo && receiving.remoteVideoOn)
        assertFalse(receiving.cameraOn || receiving.speakerOn)
        val stopped = receiving.withRemoteVideo(false)
        assertTrue(stopped.isVideo)
        assertFalse(stopped.remoteVideoOn)
    }

    @Test
    fun `caller learns how the callee responded`() {
        assertNull(CallPolicy.endReasonFor(outgoingRinging, RemoteCallStatus.RINGING))
        assertNull(CallPolicy.endReasonFor(outgoingRinging, RemoteCallStatus.ACCEPTED))
        assertEquals(CallEndReason.REJECTED, CallPolicy.endReasonFor(outgoingRinging, RemoteCallStatus.DECLINED))
        assertEquals(CallEndReason.BUSY, CallPolicy.endReasonFor(outgoingRinging, RemoteCallStatus.BUSY))
        assertEquals(CallEndReason.REMOTE_HUNG_UP, CallPolicy.endReasonFor(outgoingConnected, RemoteCallStatus.ENDED))
        assertEquals(CallEndReason.REMOTE_HUNG_UP, CallPolicy.endReasonFor(outgoingConnected, null))
    }

    @Test
    fun `callee sees a missed call when the caller gives up first`() {
        assertEquals(CallEndReason.MISSED, CallPolicy.endReasonFor(incomingRinging, RemoteCallStatus.MISSED))
        assertEquals(CallEndReason.MISSED, CallPolicy.endReasonFor(incomingRinging, RemoteCallStatus.ENDED))
        assertEquals(CallEndReason.MISSED, CallPolicy.endReasonFor(incomingRinging, null))
        assertEquals(CallEndReason.REMOTE_HUNG_UP, CallPolicy.endReasonFor(incomingConnected, RemoteCallStatus.ENDED))
    }

    @Test
    fun `a callee's own decline or busy status does not end its call twice`() {
        assertNull(CallPolicy.endReasonFor(incomingRinging, RemoteCallStatus.DECLINED))
        assertNull(CallPolicy.endReasonFor(incomingRinging, RemoteCallStatus.BUSY))
    }

    @Test
    fun `an ended call ignores further updates`() {
        assertNull(CallPolicy.endReasonFor(state(CallDirection.OUTGOING, CallPhase.ENDED), RemoteCallStatus.ENDED))
    }

    @Test
    fun `local endings write the status the rules allow`() {
        assertEquals(RemoteCallStatus.MISSED, CallPolicy.statusForLocalEnd(outgoingRinging, CallEndReason.HUNG_UP))
        assertEquals(RemoteCallStatus.MISSED, CallPolicy.statusForLocalEnd(outgoingRinging, CallEndReason.NO_ANSWER))
        assertEquals(RemoteCallStatus.ENDED, CallPolicy.statusForLocalEnd(outgoingConnected, CallEndReason.HUNG_UP))
        assertEquals(RemoteCallStatus.DECLINED, CallPolicy.statusForLocalEnd(incomingRinging, CallEndReason.DECLINED))
        assertEquals(RemoteCallStatus.ENDED, CallPolicy.statusForLocalEnd(incomingConnected, CallEndReason.FAILED))
        assertNull(CallPolicy.statusForLocalEnd(outgoingConnected, CallEndReason.REMOTE_HUNG_UP))
        assertNull(CallPolicy.statusForLocalEnd(incomingRinging, CallEndReason.MISSED))
    }

    @Test
    fun `the side that sees the call end last deletes the server copy`() {
        assertTrue(CallPolicy.shouldDeleteServerCopy(CallEndReason.REMOTE_HUNG_UP))
        assertTrue(CallPolicy.shouldDeleteServerCopy(CallEndReason.REJECTED))
        assertTrue(CallPolicy.shouldDeleteServerCopy(CallEndReason.MISSED))
        assertFalse(CallPolicy.shouldDeleteServerCopy(CallEndReason.HUNG_UP))
        assertFalse(CallPolicy.shouldDeleteServerCopy(CallEndReason.DECLINED))
    }

    @Test
    fun `stale incoming calls are ignored`() {
        val now = 1_000_000L
        assertTrue(CallPolicy.isFreshIncoming(now - 5_000, now))
        assertTrue(CallPolicy.isFreshIncoming(null, now))
        assertFalse(CallPolicy.isFreshIncoming(now - CallPolicy.INCOMING_MAX_AGE_MS - 1, now))
    }

    @Test
    fun `remote status wire values match the firestore rules`() {
        assertEquals(
            listOf("ringing", "accepted", "declined", "busy", "missed", "ended"),
            RemoteCallStatus.entries.map { it.wire },
        )
        assertEquals(RemoteCallStatus.BUSY, RemoteCallStatus.fromWire("busy"))
        assertNull(RemoteCallStatus.fromWire("bogus"))
        assertFalse(RemoteCallStatus.ACCEPTED.isFinal)
        assertTrue(RemoteCallStatus.MISSED.isFinal)
    }

    @Test
    fun `signals survive serialization`() {
        val signals = listOf(
            CallSignal.Offer("sdp-offer", video = false),
            CallSignal.Answer("sdp-answer"),
            CallSignal.Ice(null, 1, "candidate:2"),
        )
        signals.forEach { assertEquals(it, CallSignal.decode(CallSignal.encode(it))) }
    }
}
