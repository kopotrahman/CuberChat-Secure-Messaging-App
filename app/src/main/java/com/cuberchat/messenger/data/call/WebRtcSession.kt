package com.cuberchat.messenger.data.call

import com.cuberchat.messenger.domain.call.CallSignal
import com.cuberchat.messenger.domain.call.IceServerConfig
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * One call's WebRTC peer connection: microphone, optional camera, and the
 * offer/answer/ICE steps. Media is end-to-end encrypted by WebRTC itself
 * (DTLS-SRTP), keyed through the encrypted signaling.
 *
 * Not thread-safe: [CallManager] calls it from a single-threaded dispatcher.
 * [Listener] callbacks arrive on WebRTC's own threads.
 */
class WebRtcSession(
    environment: WebRtcEnvironment,
    iceServers: List<IceServerConfig>,
    /** Negotiate video (both directions). */
    private val video: Boolean,
    /** Capture and send the camera (needs the CAMERA permission). */
    sendVideo: Boolean,
    private val listener: Listener,
) {
    interface Listener {
        fun onLocalCandidate(candidate: CallSignal.Ice)
        fun onConnectionStateChanged(state: PeerConnection.PeerConnectionState)
        fun onRemoteVideoTrack(track: VideoTrack)
    }

    private val context = environment.context
    private val eglContext = environment.eglBase.eglBaseContext

    private val audioDeviceModule = JavaAudioDeviceModule.builder(context)
        .setUseHardwareAcousticEchoCanceler(true)
        .setUseHardwareNoiseSuppressor(true)
        .createAudioDeviceModule()

    private val factory: PeerConnectionFactory = run {
        environment.ensureInitialized()
        PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioDeviceModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglContext))
            .createPeerConnectionFactory()
    }

    private val audioSource = factory.createAudioSource(MediaConstraints())
    private val audioTrack: AudioTrack = factory.createAudioTrack("audio0", audioSource)

    private var capturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var capturing = false

    /** This phone's camera, for the local preview. Null for audio calls or without a camera. */
    val localVideoTrack: VideoTrack? = if (video && sendVideo) createCameraTrack() else null

    private val peer: PeerConnection = factory.createPeerConnection(rtcConfiguration(iceServers), Observer())
        ?: error("PeerConnection could not be created")

    private var remoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var closed = false

    init {
        peer.addTrack(audioTrack, listOf(STREAM_ID))
        localVideoTrack?.let { peer.addTrack(it, listOf(STREAM_ID)) }
    }

    /** Caller: creates the offer and sets it locally. @return the offer SDP. */
    suspend fun createOffer(): String {
        val offer = awaitCreate { peer.createOffer(it, constraints()) }
        awaitSet { peer.setLocalDescription(it, offer) }
        return offer.description
    }

    /** Callee: applies the caller's offer and creates the answer. @return the answer SDP. */
    suspend fun acceptOffer(offerSdp: String): String {
        awaitSet { peer.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, offerSdp)) }
        onRemoteDescriptionSet()
        val answer = awaitCreate { peer.createAnswer(it, constraints()) }
        awaitSet { peer.setLocalDescription(it, answer) }
        return answer.description
    }

    /** Caller: applies the callee's answer. */
    suspend fun applyAnswer(answerSdp: String) {
        awaitSet { peer.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, answerSdp)) }
        onRemoteDescriptionSet()
    }

    /** Candidates may arrive before the remote description; they are queued until then. */
    fun addRemoteCandidate(ice: CallSignal.Ice) {
        if (closed) return
        val candidate = IceCandidate(ice.sdpMid, ice.sdpMLineIndex, ice.candidate)
        if (remoteDescriptionSet) peer.addIceCandidate(candidate) else pendingRemoteCandidates += candidate
    }

    fun setMicEnabled(enabled: Boolean) {
        audioTrack.setEnabled(enabled)
    }

    /** Turning the camera off also stops capturing, so the camera indicator goes out. */
    fun setCameraEnabled(enabled: Boolean) {
        val capturer = capturer ?: return
        localVideoTrack?.setEnabled(enabled)
        if (enabled && !capturing) {
            capturer.startCapture(CAPTURE_WIDTH, CAPTURE_HEIGHT, CAPTURE_FPS)
            capturing = true
        } else if (!enabled && capturing) {
            runCatching { capturer.stopCapture() }
            capturing = false
        }
    }

    /** @param onSwitched receives true when the front camera is now in use. */
    fun switchCamera(onSwitched: (Boolean) -> Unit) {
        capturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) = onSwitched(isFrontCamera)
            override fun onCameraSwitchError(errorDescription: String?) = Unit
        })
    }

    fun close() {
        if (closed) return
        closed = true
        if (capturing) runCatching { capturer?.stopCapture() }
        runCatching { peer.dispose() }
        runCatching { capturer?.dispose() }
        runCatching { localVideoTrack?.dispose() }
        runCatching { videoSource?.dispose() }
        runCatching { textureHelper?.dispose() }
        runCatching { audioTrack.dispose() }
        runCatching { audioSource.dispose() }
        runCatching { factory.dispose() }
        runCatching { audioDeviceModule.release() }
    }

    private fun createCameraTrack(): VideoTrack? {
        val enumerator = Camera2Enumerator(context)
        val names = enumerator.deviceNames
        val name = names.firstOrNull(enumerator::isFrontFacing) ?: names.firstOrNull() ?: return null
        val cameraCapturer = enumerator.createCapturer(name, null) ?: return null
        val helper = SurfaceTextureHelper.create("CallCapture", eglContext)
        val source = factory.createVideoSource(false)
        cameraCapturer.initialize(helper, context, source.capturerObserver)
        cameraCapturer.startCapture(CAPTURE_WIDTH, CAPTURE_HEIGHT, CAPTURE_FPS)
        capturer = cameraCapturer
        textureHelper = helper
        videoSource = source
        capturing = true
        return factory.createVideoTrack("video0", source)
    }

    private fun onRemoteDescriptionSet() {
        remoteDescriptionSet = true
        pendingRemoteCandidates.forEach(peer::addIceCandidate)
        pendingRemoteCandidates.clear()
    }

    private fun constraints() = MediaConstraints().apply {
        mandatory += MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true")
        mandatory += MediaConstraints.KeyValuePair("OfferToReceiveVideo", video.toString())
    }

    private fun rtcConfiguration(servers: List<IceServerConfig>) = PeerConnection.RTCConfiguration(
        servers.map { server ->
            PeerConnection.IceServer.builder(server.urls)
                .setUsername(server.username.orEmpty())
                .setPassword(server.credential.orEmpty())
                .createIceServer()
        },
    ).apply {
        sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
        rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
    }

    private suspend fun awaitCreate(start: (SdpObserver) -> Unit): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            start(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) {
                    if (continuation.isActive) continuation.resume(description)
                }

                override fun onCreateFailure(error: String?) {
                    if (continuation.isActive) continuation.resumeWithException(IllegalStateException("SDP create failed"))
                }

                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            })
        }

    private suspend fun awaitSet(start: (SdpObserver) -> Unit): Unit =
        suspendCancellableCoroutine { continuation ->
            start(object : SdpObserver {
                override fun onSetSuccess() {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onSetFailure(error: String?) {
                    if (continuation.isActive) continuation.resumeWithException(IllegalStateException("SDP set failed"))
                }

                override fun onCreateSuccess(description: SessionDescription?) = Unit
                override fun onCreateFailure(error: String?) = Unit
            })
        }

    private inner class Observer : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) =
            listener.onLocalCandidate(CallSignal.Ice(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp))

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) =
            listener.onConnectionStateChanged(newState)

        override fun onTrack(transceiver: RtpTransceiver) {
            (transceiver.receiver.track() as? VideoTrack)?.let(listener::onRemoteVideoTrack)
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
        override fun onAddStream(stream: MediaStream?) = Unit
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    private companion object {
        const val STREAM_ID = "cuberchat"
        const val CAPTURE_WIDTH = 1280
        const val CAPTURE_HEIGHT = 720
        const val CAPTURE_FPS = 30
    }
}
