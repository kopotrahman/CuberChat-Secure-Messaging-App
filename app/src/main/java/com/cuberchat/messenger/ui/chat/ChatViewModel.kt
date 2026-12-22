package com.cuberchat.messenger.ui.chat

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.data.call.CallManager
import com.cuberchat.messenger.data.local.ticker
import com.cuberchat.messenger.data.media.ChatPhotoEncoder
import com.cuberchat.messenger.data.media.LocationFinder
import com.cuberchat.messenger.data.media.VoicePlayback
import com.cuberchat.messenger.data.media.VoicePlayer
import com.cuberchat.messenger.data.media.VoiceRecorder
import com.cuberchat.messenger.data.presence.PresenceTracker
import com.cuberchat.messenger.domain.call.CallMedia
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.ActiveStatus
import com.cuberchat.messenger.domain.model.AttachmentLimits
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.model.Draft
import com.cuberchat.messenger.domain.repository.ChatRepository
import com.cuberchat.messenger.domain.repository.ContactsRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.cuberchat.messenger.ui.common.toMessageRes
import com.cuberchat.messenger.vault.AutoLockController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ComposerState(
    val text: String = "",
    @StringRes val error: Int? = null,
    /** Length of the voice note being recorded, or null when not recording. */
    val recordingMs: Long? = null,
    /** A photo is being shrunk or a position looked up. */
    val isPreparing: Boolean = false,
) {
    val canSend: Boolean get() = InputValidator.isValidMessage(text)
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    clock: Clock,
    private val chats: ChatRepository,
    private val contacts: ContactsRepository,
    private val calls: CallManager,
    private val photos: ChatPhotoEncoder,
    private val location: LocationFinder,
    private val recorder: VoiceRecorder,
    private val player: VoicePlayer,
    private val autoLock: AutoLockController,
    presence: PresenceTracker,
) : ViewModel() {

    // Key matches ChatRoute.peerId (type-safe navigation stores arguments by property name).
    val peerId: String = checkNotNull(savedStateHandle["peerId"])

    val contact: StateFlow<Contact?> = contacts.observeContact(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<ChatMessage>?> = chats.observeMessages(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val timerSeconds: StateFlow<Long> = chats.observeTimer(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** Null when hidden or unknown. */
    val activeStatus: StateFlow<ActiveStatus?> = presence.observe(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val voicePlayback: StateFlow<VoicePlayback?> = player.playback
    private var recordingTimer: Job? = null

    /** Drives the per-message countdown badges. */
    val now: StateFlow<Long> = clock.ticker(1_000)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.now())

    private val _composer = MutableStateFlow(ComposerState())
    val composer: StateFlow<ComposerState> = _composer.asStateFlow()

    init {
        // Catch key changes as soon as the chat is opened.
        viewModelScope.launch { runCatching { contacts.refresh(peerId) } }
    }

    fun onTextChange(value: String) {
        if (value.length <= InputValidator.MAX_MESSAGE_LENGTH) _composer.update { it.copy(text = value, error = null) }
    }

    fun send() {
        val text = _composer.value.text.trim()
        if (!InputValidator.isValidMessage(text)) return
        _composer.update { it.copy(text = "", error = null) }
        launchReportingErrors { chats.send(peerId, Draft.Text(text)) }
    }

    /** Choosing a photo leaves the app for a moment; see [AutoLockController.expectReturn]. */
    fun onPickerOpening() = autoLock.expectReturn()

    fun sendPhoto(uri: Uri) = prepareAndSend { photos.encode(uri) }

    /** A location permission must already be granted. */
    fun sendLocation() = prepareAndSend { Draft.Location(location.current()) }

    /** Microphone permission must already be granted. */
    fun startRecording() {
        if (calls.state.value?.isActive == true || _composer.value.recordingMs != null) return
        player.stop()
        if (!recorder.start()) {
            _composer.update { it.copy(error = R.string.chat_voice_failed) }
            return
        }
        _composer.update { it.copy(recordingMs = 0, error = null) }
        val startedAt = SystemClock.elapsedRealtime()
        recordingTimer = viewModelScope.launch {
            while (true) {
                delay(RECORDING_TICK_MS)
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                if (elapsed >= AttachmentLimits.MAX_VOICE_MS) return@launch sendRecording()
                // A call needs the microphone.
                if (calls.state.value?.isActive == true) return@launch cancelRecording()
                _composer.update { it.copy(recordingMs = elapsed) }
            }
        }
    }

    fun cancelRecording() {
        recorder.cancel()
        endRecording()
    }

    fun sendRecording() {
        if (_composer.value.recordingMs == null) return
        endRecording()
        launchReportingErrors {
            val note = recorder.stop()
            if (note == null) _composer.update { it.copy(error = R.string.chat_voice_too_short) } else chats.send(peerId, note)
        }
    }

    private fun endRecording() {
        _composer.update { it.copy(recordingMs = null) }
        recordingTimer?.cancel()
        recordingTimer = null
    }

    suspend fun attachment(messageId: String): ByteArray? = runCatching { chats.attachment(messageId) }.getOrNull()

    fun voicePositionMs(): Long = player.positionMs

    fun toggleVoice(messageId: String) {
        val current = player.playback.value
        when {
            current?.messageId != messageId -> viewModelScope.launch {
                val audio = attachment(messageId)
                val started = audio != null && runCatching { player.play(messageId, audio) }.isSuccess
                if (!started) _composer.update { it.copy(error = R.string.chat_voice_unplayable) }
            }
            current.playing -> player.pause()
            else -> player.resume()
        }
    }

    /** The chat left the screen: discard a running recording and stop playback. */
    fun stopAudio() {
        if (_composer.value.recordingMs != null) cancelRecording()
        player.stop()
    }

    override fun onCleared() = stopAudio()

    private fun prepareAndSend(prepare: suspend () -> Draft) {
        if (_composer.value.isPreparing) return
        _composer.update { it.copy(isPreparing = true, error = null) }
        launchReportingErrors {
            val draft = try {
                prepare()
            } finally {
                _composer.update { it.copy(isPreparing = false) }
            }
            chats.send(peerId, draft)
        }
    }

    fun retry(messageId: String) = launchReportingErrors { chats.retry(messageId) }

    fun setTimer(seconds: Long) = launchReportingErrors { chats.setTimer(peerId, seconds) }

    /** True while any call is in progress: only one call at a time. */
    val inCall: StateFlow<Boolean> = calls.state.map { it?.isActive == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Microphone (and camera for video) permission must already be granted. */
    fun startCall(video: Boolean) {
        val name = contact.value?.displayName ?: return
        calls.startCall(peerId, name, if (video) CallMedia.VIDEO else CallMedia.AUDIO)
    }

    /** Called while the chat is on screen and resumed. */
    fun markRead() {
        viewModelScope.launch { runCatching { chats.markRead(peerId) } }
    }

    private fun launchReportingErrors(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _composer.update { it.copy(error = e.toMessageRes()) }
            }
        }
    }

    private companion object {
        const val RECORDING_TICK_MS = 200L
    }
}
