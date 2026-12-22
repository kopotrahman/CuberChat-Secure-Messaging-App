package com.cuberchat.messenger.ui.call

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.data.call.CallManager
import com.cuberchat.messenger.domain.call.CallState
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@HiltViewModel
class CallViewModel @Inject constructor(
    private val calls: CallManager,
    vault: VaultManager,
) : ViewModel() {

    /**
     * The call to show, if any. A call only appears in the vault it belongs to:
     * a real call never surfaces inside the decoy (and vice versa), even if the
     * vault was re-opened with the other PIN mid-call.
     */
    val call: StateFlow<CallState?> = combine(calls.state, vault.session) { call, session ->
        call?.takeIf { session != null && session.isDecoy == it.isDecoy }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val localVideo: StateFlow<VideoTrack?> = calls.localVideo
    val remoteVideo: StateFlow<VideoTrack?> = calls.remoteVideo
    val eglContext: EglBase.Context get() = calls.eglContext

    fun accept() = calls.accept()
    fun decline() = calls.decline()
    fun hangUp() = calls.hangUp()
    fun toggleMute() = calls.toggleMute()
    fun toggleSpeaker() = calls.toggleSpeaker()
    fun toggleCamera() = calls.toggleCamera()
    fun turnOnCamera() = calls.turnOnCamera()
    fun switchCamera() = calls.switchCamera()
}
