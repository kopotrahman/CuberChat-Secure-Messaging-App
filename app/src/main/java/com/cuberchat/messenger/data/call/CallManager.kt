package com.cuberchat.messenger.data.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.cuberchat.messenger.data.local.LocalWriter
import com.cuberchat.messenger.data.push.CallNotifier
import com.cuberchat.messenger.data.push.PushRelayClient
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.call.CallDirection
import com.cuberchat.messenger.domain.call.CallEndReason
import com.cuberchat.messenger.domain.call.CallMedia
import com.cuberchat.messenger.domain.call.CallPhase
import com.cuberchat.messenger.domain.call.CallPolicy
import com.cuberchat.messenger.domain.call.CallSignal
import com.cuberchat.messenger.domain.call.CallSignalPart
import com.cuberchat.messenger.domain.call.CallState
import com.cuberchat.messenger.domain.call.IceServerConfig
import com.cuberchat.messenger.domain.call.RemoteCallStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.EglBase
import org.webrtc.PeerConnection
import org.webrtc.VideoTrack
import timber.log.Timber

/**
 * Runs 1:1 audio and video calls: WebRTC peer-to-peer media, with signaling
 * HPKE-encrypted and relayed through Firestore. One call at a time.
 *
 * Duress handling: calls placed from the decoy vault never touch the network;
 * they ring and go unanswered. Incoming calls are only surfaced while the real
 * vault is open (see [IncomingCallWatcher]).
 *
 * All state changes run on one single-threaded dispatcher, so no locking is needed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CallManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val signaling: FirestoreCallSignaling,
    private val codec: CallSignalCodec,
    private val relay: PushRelayClient,
    private val environment: WebRtcEnvironment,
    private val audio: CallAudioController,
    private val ringer: Ringer,
    private val notifier: CallNotifier,
    private val writer: LocalWriter,
    @ApplicationScope appScope: CoroutineScope,
) {
    private val scope = CoroutineScope(
        SupervisorJob(appScope.coroutineContext[Job]) + Dispatchers.Default.limitedParallelism(1),
    )

    private val _state = MutableStateFlow<CallState?>(null)
    /** The current (or just-ended) call, or null. */
    val state: StateFlow<CallState?> = _state.asStateFlow()

    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()

    val eglContext: EglBase.Context get() = environment.eglBase.eglBaseContext

    private var active: ActiveCall? = null

    /** Incoming call IDs already handled, so repeated snapshots do not ring twice. */
    private val seenIncoming = LinkedHashSet<String>()

    private class ActiveCall(
        val callId: String,
        val selfId: String,
        val peerId: String,
        val isDecoy: Boolean,
        /** Incoming only: the decrypted offer SDP. */
        val offerSdp: String? = null,
    ) {
        var session: WebRtcSession? = null
        val jobs = mutableListOf<Job>()
        var answerApplied = false
        /** False until the call document exists; local candidates wait until then. */
        var signalingReady = false
        val pendingLocalCandidates = mutableListOf<CallSignal.Ice>()
        val appliedRemoteCandidates = mutableSetOf<String>()
        var disconnectWatch: Job? = null
    }

    // ---- Outgoing ----------------------------------------------------------

    /** Calls [peerId]. Audio permission (and camera for video) must already be granted. */
    fun startCall(peerId: String, peerName: String, media: CallMedia) {
        scope.launch {
            if (active != null) return@launch
            val session = vault.session.value ?: return@launch
            val selfId = auth.currentUserIdOrNull() ?: return@launch
            val callId = UUID.randomUUID().toString()
            val call = ActiveCall(callId, selfId, peerId, session.isDecoy).also { active = it }
            _state.value = CallState(
                callId = callId,
                peerId = peerId,
                peerName = peerName,
                media = media,
                direction = CallDirection.OUTGOING,
                phase = CallPhase.RINGING,
                isDecoy = session.isDecoy,
                cameraOn = media == CallMedia.VIDEO && cameraGranted(),
            )
            ringer.startRingback()
            call.jobs += scope.launch {
                delay(CallPolicy.RING_TIMEOUT_MS)
                if (_state.value?.phase == CallPhase.RINGING) end(call, CallEndReason.NO_ANSWER)
            }
            // The decoy only pretends: nothing leaves the phone and nobody answers.
            if (call.isDecoy) return@launch

            // Cancelled by end() if the user hangs up mid-setup.
            call.jobs += checkNotNull(coroutineContext[Job])
            startMedia(media == CallMedia.VIDEO)
            try {
                val rtc = openSession(call, media)
                val offer = rtc.createOffer()
                val sealed = codec.seal(
                    CallSignal.Offer(offer, video = media == CallMedia.VIDEO),
                    callId,
                    CallSignalPart.OFFER,
                    selfId,
                    peerId,
                )
                // Cancelled while preparing: never ring the peer for a call that is already over.
                ensureStillActive(call)
                signaling.create(callId, selfId, peerId, CallSignalCodec.SCHEME, sealed)
                if (active !== call) {
                    runCatching { signaling.setStatus(callId, RemoteCallStatus.MISSED) }
                    return@launch
                }
                call.signalingReady = true
                flushLocalCandidates(call)
                relay.notifyCall(callId)
                call.jobs += scope.launch { observeCall(call) }
                call.jobs += scope.launch { applyRemoteCandidates(call) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: CallAbandoned) {
                // Hung up while setting up; end() already cleaned up.
            } catch (e: Exception) {
                log("Start call", e)
                end(call, CallEndReason.FAILED)
            }
        }
    }

    // ---- Incoming ----------------------------------------------------------

    /** A ringing call addressed to this user, seen while the real vault is open. */
    fun onIncoming(record: CallRecord, peerName: String) {
        scope.launch {
            if (!seenIncoming.add(record.callId)) return@launch
            trimSeen()
            if (active != null) {
                runCatching { signaling.setStatus(record.callId, RemoteCallStatus.BUSY) }
                return@launch
            }
            val selfId = auth.currentUserIdOrNull() ?: return@launch
            val offer = runCatching {
                codec.open(record.offer, record.callId, CallSignalPart.OFFER, record.callerId) as CallSignal.Offer
            }.onFailure { log("Offer decrypt", it) }.getOrNull() ?: return@launch

            val call = ActiveCall(record.callId, selfId, record.callerId, isDecoy = false, offerSdp = offer.sdp)
            active = call
            val media = if (offer.video) CallMedia.VIDEO else CallMedia.AUDIO
            _state.value = CallState(
                callId = record.callId,
                peerId = record.callerId,
                peerName = peerName,
                media = media,
                direction = CallDirection.INCOMING,
                phase = CallPhase.RINGING,
            )
            if (isAppInForeground()) ringer.startRinging() else notifier.showIncoming()
            call.jobs += scope.launch { observeCall(call) }
            call.jobs += scope.launch {
                val age = record.createdAt?.let { System.currentTimeMillis() - it } ?: 0
                delay((CallPolicy.INCOMING_MAX_AGE_MS - age).coerceAtLeast(0))
                if (_state.value?.phase == CallPhase.RINGING) end(call, CallEndReason.MISSED)
            }
        }
    }

    /** Answers the ringing incoming call. Audio permission must already be granted. */
    fun accept() {
        scope.launch {
            val call = active ?: return@launch
            val state = _state.value ?: return@launch
            if (state.direction != CallDirection.INCOMING || state.phase != CallPhase.RINGING) return@launch
            val offerSdp = call.offerSdp ?: return@launch
            ringer.stop()
            notifier.cancelIncoming()
            _state.update { it?.copy(phase = CallPhase.CONNECTING, cameraOn = it.isVideo && cameraGranted()) }
            call.jobs += checkNotNull(coroutineContext[Job])
            startMedia(state.isVideo)
            try {
                val rtc = openSession(call, state.media)
                // The call document exists, so local candidates can be written straight away.
                call.signalingReady = true
                call.jobs += scope.launch { applyRemoteCandidates(call) }
                val answer = rtc.acceptOffer(offerSdp)
                val sealed = codec.seal(CallSignal.Answer(answer), call.callId, CallSignalPart.ANSWER, call.selfId, call.peerId)
                ensureStillActive(call)
                signaling.answer(call.callId, sealed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: CallAbandoned) {
                // Hung up while answering; end() already cleaned up.
            } catch (e: Exception) {
                log("Accept", e)
                end(call, CallEndReason.FAILED)
            }
        }
    }

    fun decline() {
        scope.launch { active?.let { end(it, CallEndReason.DECLINED) } }
    }

    /** Ends (or cancels, or declines) the current call. */
    fun hangUp() {
        scope.launch {
            val call = active ?: return@launch
            val state = _state.value
            val ringingIn = state?.direction == CallDirection.INCOMING && state.phase == CallPhase.RINGING
            end(call, if (ringingIn) CallEndReason.DECLINED else CallEndReason.HUNG_UP)
        }
    }

    // ---- In-call controls ---------------------------------------------------

    fun toggleMute() = control { call, state ->
        val muted = !state.micMuted
        call.session?.setMicEnabled(!muted)
        state.copy(micMuted = muted)
    }

    fun toggleSpeaker() = control { _, state ->
        val on = !state.speakerOn
        audio.setSpeaker(on)
        state.copy(speakerOn = on)
    }

    fun toggleCamera() = control { call, state ->
        if (!state.isVideo || call.session?.localVideoTrack == null) return@control state
        val on = !state.cameraOn
        call.session?.setCameraEnabled(on)
        state.copy(cameraOn = on)
    }

    /** Turns the camera on; in a voice call this makes it a video call. Camera permission must already be granted. */
    fun turnOnCamera() = control { call, state ->
        val session = call.session
        if (state.phase != CallPhase.CONNECTED || session == null || !cameraGranted()) return@control state
        if (!session.enableCamera()) return@control state
        _localVideo.value = session.localVideoTrack
        // Restarted so the service may also use the camera in the background.
        CallForegroundService.start(context, video = true)
        state.withCameraOn().also { if (it.speakerOn != state.speakerOn) audio.setSpeaker(it.speakerOn) }
    }

    fun switchCamera() = control { call, state ->
        call.session?.switchCamera { front -> _state.update { it?.copy(frontCamera = front) } }
        state
    }

    private fun control(block: (ActiveCall, CallState) -> CallState) {
        scope.launch {
            val call = active ?: return@launch
            val state = _state.value ?: return@launch
            _state.value = block(call, state)
        }
    }

    // ---- Internals ----------------------------------------------------------

    /** Thrown when the user ended [call] while a setup step was suspended. */
    private class CallAbandoned : Exception()

    private fun ensureStillActive(call: ActiveCall) {
        if (active !== call) throw CallAbandoned()
    }

    private suspend fun openSession(call: ActiveCall, media: CallMedia): WebRtcSession {
        val servers = relay.iceServers() ?: DEFAULT_ICE_SERVERS
        ensureStillActive(call)
        val session = WebRtcSession(
            environment = environment,
            iceServers = servers,
            sendVideo = media == CallMedia.VIDEO && cameraGranted(),
            listener = object : WebRtcSession.Listener {
                override fun onLocalCandidate(candidate: CallSignal.Ice) {
                    scope.launch { if (active === call) sendLocalCandidate(call, candidate) }
                }

                override fun onConnectionStateChanged(state: PeerConnection.PeerConnectionState) {
                    scope.launch { if (active === call) onConnectionState(call, state) }
                }

                override fun onRemoteVideoTrack(track: VideoTrack) {
                    scope.launch { if (active === call) _remoteVideo.value = track }
                }
            },
        )
        call.session = session
        _localVideo.value = session.localVideoTrack
        call.jobs += scope.launch {
            while (true) {
                delay(REMOTE_VIDEO_CHECK_MS)
                _state.update { it?.withRemoteVideo(session.isReceivingVideo) }
            }
        }
        return session
    }

    private fun startMedia(video: Boolean) {
        CallForegroundService.start(context, video)
        audio.start(speakerOn = video)
    }

    private suspend fun observeCall(call: ActiveCall) {
        signaling.observe(call.callId)
            .catch { log("Call listener", it) }
            .collect { record ->
                val state = _state.value ?: return@collect
                if (active !== call) return@collect
                val answer = record?.answer
                if (state.direction == CallDirection.OUTGOING && answer != null && !call.answerApplied) {
                    call.answerApplied = true
                    ringer.stop()
                    _state.update { it?.copy(phase = CallPhase.CONNECTING) }
                    try {
                        val signal = codec.open(answer, call.callId, CallSignalPart.ANSWER, call.peerId) as CallSignal.Answer
                        call.session?.applyAnswer(signal.sdp)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("Answer", e)
                        end(call, CallEndReason.FAILED)
                        return@collect
                    }
                }
                CallPolicy.endReasonFor(_state.value ?: return@collect, record?.status)?.let { end(call, it) }
            }
    }

    private suspend fun applyRemoteCandidates(call: ActiveCall) {
        signaling.candidates(call.callId, call.peerId)
            .catch { log("Candidate listener", it) }
            .collect { records ->
                for (record in records) {
                    if (!call.appliedRemoteCandidates.add(record.id)) continue
                    runCatching {
                        val ice = codec.open(record.payload, call.callId, CallSignalPart.ice(record.id), call.peerId) as CallSignal.Ice
                        call.session?.addRemoteCandidate(ice)
                    }.onFailure { log("Candidate", it) }
                }
            }
    }

    private suspend fun sendLocalCandidate(call: ActiveCall, candidate: CallSignal.Ice) {
        if (!call.signalingReady) {
            call.pendingLocalCandidates += candidate
            return
        }
        val candidateId = UUID.randomUUID().toString()
        runCatching {
            val sealed = codec.seal(candidate, call.callId, CallSignalPart.ice(candidateId), call.selfId, call.peerId)
            signaling.addCandidate(call.callId, candidateId, call.selfId, sealed)
        }.onFailure { log("Send candidate", it) }
    }

    private suspend fun flushLocalCandidates(call: ActiveCall) {
        val pending = call.pendingLocalCandidates.toList()
        call.pendingLocalCandidates.clear()
        pending.forEach { sendLocalCandidate(call, it) }
    }

    private fun onConnectionState(call: ActiveCall, connection: PeerConnection.PeerConnectionState) {
        when (connection) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
                call.disconnectWatch?.cancel()
                ringer.stop()
                _state.update { state ->
                    state?.copy(
                        phase = CallPhase.CONNECTED,
                        connectedAtElapsed = state.connectedAtElapsed ?: SystemClock.elapsedRealtime(),
                    )
                }
            }
            // A network change can briefly disconnect; give ICE time to recover.
            PeerConnection.PeerConnectionState.DISCONNECTED -> {
                call.disconnectWatch?.cancel()
                call.disconnectWatch = scope.launch {
                    delay(DISCONNECT_GRACE_MS)
                    end(call, CallEndReason.FAILED)
                }
            }
            PeerConnection.PeerConnectionState.FAILED -> end(call, CallEndReason.FAILED)
            else -> Unit
        }
    }

    /**
     * Tears the call down. Not suspending, because it is often called from one
     * of the call's own jobs, which it cancels; the network clean-up runs in a
     * fresh coroutine.
     */
    private fun end(call: ActiveCall, reason: CallEndReason) {
        if (active !== call) return
        active = null
        val state = _state.value
        call.jobs.forEach { it.cancel() }
        call.disconnectWatch?.cancel()
        ringer.stop()
        notifier.cancelIncoming()
        // Detach the UI from the tracks before they are disposed.
        _localVideo.value = null
        _remoteVideo.value = null
        call.session?.close()
        audio.stop()
        CallForegroundService.stop(context)
        if (state == null) return

        val durationSeconds = state.connectedAtElapsed?.let { (SystemClock.elapsedRealtime() - it) / 1000 }
        _state.value = state.copy(phase = CallPhase.ENDED, endReason = reason)
        scope.launch {
            if (!call.isDecoy) {
                CallPolicy.statusForLocalEnd(state, reason)?.let { status ->
                    runCatching { signaling.setStatus(call.callId, status) }.onFailure { log("End status", it) }
                }
                if (CallPolicy.shouldDeleteServerCopy(reason)) {
                    runCatching { signaling.delete(call.callId) }.onFailure { log("Delete call", it) }
                }
            }
            recordInChat(state, durationSeconds)
            delay(CallPolicy.ENDED_SCREEN_MS)
            if (_state.value?.callId == state.callId && _state.value?.phase == CallPhase.ENDED) _state.value = null
        }
    }

    /** Leaves "Missed video call" / "Outgoing audio call · 2:31" in the chat, in the vault the call belongs to. */
    private suspend fun recordInChat(state: CallState, durationSeconds: Long?) {
        val session = vault.session.value ?: return
        if (session.isDecoy != state.isDecoy) return
        runCatching {
            writer.addSystemEvent(
                state.peerId,
                SystemEvents.call(state.isVideo, state.direction == CallDirection.OUTGOING, durationSeconds),
            )
        }.onFailure { log("Call record", it) }
    }

    private fun cameraGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private suspend fun isAppInForeground(): Boolean = withContext(Dispatchers.Main) {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    private fun trimSeen() {
        while (seenIncoming.size > MAX_SEEN) seenIncoming.remove(seenIncoming.first())
    }

    // Only the step and failure type: never SDP, candidates, keys or IDs.
    private fun log(what: String, error: Throwable) = Timber.w("%s failed: %s", what, error.javaClass.simpleName)

    private companion object {
        val DEFAULT_ICE_SERVERS = listOf(
            IceServerConfig(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")),
        )
        const val REMOTE_VIDEO_CHECK_MS = 300L
        const val DISCONNECT_GRACE_MS = 12_000L
        const val MAX_SEEN = 50
    }
}
