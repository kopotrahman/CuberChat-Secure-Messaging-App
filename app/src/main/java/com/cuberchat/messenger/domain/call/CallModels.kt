package com.cuberchat.messenger.domain.call

/** What a call carries. Video calls also carry audio. */
enum class CallMedia { AUDIO, VIDEO }

enum class CallDirection { OUTGOING, INCOMING }

/** The local view of a call's progress. */
enum class CallPhase {
    /** Outgoing: waiting for the callee. Incoming: waiting for the user to answer. */
    RINGING,

    /** Answered; WebRTC is negotiating the peer-to-peer connection. */
    CONNECTING,

    /** Media is flowing. */
    CONNECTED,

    /** Over; shown briefly, then cleared. */
    ENDED,
}

/** Why a call ended, from this device's point of view. */
enum class CallEndReason {
    /** This user hung up (or cancelled an outgoing call). */
    HUNG_UP,

    /** The other side hung up. */
    REMOTE_HUNG_UP,

    /** This user declined an incoming call. */
    DECLINED,

    /** The callee declined. */
    REJECTED,

    /** The callee is already in another call. */
    BUSY,

    /** Outgoing call not answered in time. */
    NO_ANSWER,

    /** Incoming call not answered (or the caller gave up first). */
    MISSED,

    /** Could not connect, or the connection dropped. */
    FAILED,
}

/**
 * Status of a call document on the server, the only call state the server
 * sees. Wire values must match `firestore.rules`.
 */
enum class RemoteCallStatus(val wire: String) {
    RINGING("ringing"),
    ACCEPTED("accepted"),
    DECLINED("declined"),
    BUSY("busy"),
    MISSED("missed"),
    ENDED("ended"),
    ;

    val isFinal: Boolean get() = this != RINGING && this != ACCEPTED

    companion object {
        fun fromWire(value: String?): RemoteCallStatus? = entries.firstOrNull { it.wire == value }
    }
}

/** Everything the call screen needs. Never persisted. */
data class CallState(
    val callId: String,
    val peerId: String,
    val peerName: String,
    val media: CallMedia,
    val direction: CallDirection,
    val phase: CallPhase,
    /** Calls placed from the decoy vault are simulated; shown only in the decoy vault. */
    val isDecoy: Boolean = false,
    val endReason: CallEndReason? = null,
    val micMuted: Boolean = false,
    val speakerOn: Boolean = media == CallMedia.VIDEO,
    val cameraOn: Boolean = media == CallMedia.VIDEO,
    /** The self-preview is mirrored only for the front camera. */
    val frontCamera: Boolean = true,
    /** The other side's camera picture is arriving right now. */
    val remoteVideoOn: Boolean = false,
    /** `SystemClock.elapsedRealtime()` when media started flowing; drives the call timer. */
    val connectedAtElapsed: Long? = null,
) {
    val isVideo: Boolean get() = media == CallMedia.VIDEO
    val isActive: Boolean get() = phase != CallPhase.ENDED

    /** This user's camera went live. A voice call becomes a video call and moves to the speaker. */
    fun withCameraOn(): CallState = copy(media = CallMedia.VIDEO, cameraOn = true, speakerOn = speakerOn || !isVideo)

    /**
     * The other side's picture started or stopped arriving. It turns a voice call
     * into a video call, but never switches on this user's camera or speaker.
     */
    fun withRemoteVideo(receiving: Boolean): CallState = when {
        receiving == remoteVideoOn -> this
        receiving -> copy(media = CallMedia.VIDEO, remoteVideoOn = true, cameraOn = isVideo && cameraOn)
        else -> copy(remoteVideoOn = false)
    }
}

/** A STUN/TURN server for WebRTC. */
data class IceServerConfig(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null,
)
