package com.cuberchat.messenger.domain.call

/**
 * Pure call rules: timeouts and how server status changes map to local
 * outcomes. Kept free of Android and Firebase so it is unit-tested on the JVM.
 */
object CallPolicy {
    /** An outgoing call rings this long before it counts as unanswered. */
    const val RING_TIMEOUT_MS = 45_000L

    /** Incoming calls older than this are ignored: the caller has given up by now. */
    const val INCOMING_MAX_AGE_MS = 50_000L

    /** How long the "Call ended" screen stays up. */
    const val ENDED_SCREEN_MS = 1_800L

    /** Server copies of a call are purged after this, whatever happened to it. */
    const val SERVER_LIFETIME_MS = 24L * 60 * 60 * 1000

    fun isFreshIncoming(createdAtMs: Long?, nowMs: Long): Boolean =
        createdAtMs == null || nowMs - createdAtMs in -INCOMING_MAX_AGE_MS..INCOMING_MAX_AGE_MS

    /**
     * What a change of the call document's status means locally.
     * @return the reason to end the call, or null if it continues.
     */
    fun endReasonFor(state: CallState, remote: RemoteCallStatus?): CallEndReason? {
        if (state.phase == CallPhase.ENDED) return null
        val outgoing = state.direction == CallDirection.OUTGOING
        val ringing = state.phase == CallPhase.RINGING
        return when (remote) {
            // The document was deleted: the other side cleaned up after ending.
            null -> if (!outgoing && ringing) CallEndReason.MISSED else CallEndReason.REMOTE_HUNG_UP
            RemoteCallStatus.RINGING, RemoteCallStatus.ACCEPTED -> null
            RemoteCallStatus.DECLINED -> if (outgoing) CallEndReason.REJECTED else null
            RemoteCallStatus.BUSY -> if (outgoing) CallEndReason.BUSY else null
            RemoteCallStatus.MISSED -> if (outgoing) CallEndReason.NO_ANSWER else CallEndReason.MISSED
            RemoteCallStatus.ENDED -> if (!outgoing && ringing) CallEndReason.MISSED else CallEndReason.REMOTE_HUNG_UP
        }
    }

    /**
     * The status to write when this user ends the call in [state], or null if
     * nothing should be written (the server already shows it as over).
     */
    fun statusForLocalEnd(state: CallState, reason: CallEndReason): RemoteCallStatus? = when (reason) {
        CallEndReason.DECLINED -> RemoteCallStatus.DECLINED
        CallEndReason.NO_ANSWER -> RemoteCallStatus.MISSED
        CallEndReason.HUNG_UP, CallEndReason.FAILED ->
            if (state.direction == CallDirection.OUTGOING && state.phase == CallPhase.RINGING) {
                RemoteCallStatus.MISSED
            } else {
                RemoteCallStatus.ENDED
            }
        // Ended by the other side, or a missed incoming call: nothing to report.
        CallEndReason.REMOTE_HUNG_UP, CallEndReason.REJECTED, CallEndReason.BUSY, CallEndReason.MISSED -> null
    }

    /** Whether this device should delete the call document: the side that saw it end last. */
    fun shouldDeleteServerCopy(reason: CallEndReason): Boolean = when (reason) {
        CallEndReason.REMOTE_HUNG_UP, CallEndReason.REJECTED, CallEndReason.BUSY, CallEndReason.MISSED -> true
        CallEndReason.HUNG_UP, CallEndReason.DECLINED, CallEndReason.NO_ANSWER, CallEndReason.FAILED -> false
    }
}
