package com.cuberchat.messenger.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.data.call.CallManager
import com.cuberchat.messenger.data.local.ticker
import com.cuberchat.messenger.domain.call.CallMedia
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.repository.ChatRepository
import com.cuberchat.messenger.domain.repository.ContactsRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.cuberchat.messenger.ui.common.toMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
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
) : ViewModel() {

    // Key matches ChatRoute.peerId (type-safe navigation stores arguments by property name).
    val peerId: String = checkNotNull(savedStateHandle["peerId"])

    val contact: StateFlow<Contact?> = contacts.observeContact(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<ChatMessage>?> = chats.observeMessages(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val timerSeconds: StateFlow<Long> = chats.observeTimer(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** Drives the per-message countdown badges. */
    val now: StateFlow<Long> = clock.ticker(1_000)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.now())

    private val _composer = MutableStateFlow(ComposerState())
    val composer: StateFlow<ComposerState> = _composer.asStateFlow()

    init {
        // Catch key changes as soon as the chat is opened.
        viewModelScope.launch { runCatching { contacts.refreshKey(peerId) } }
    }

    fun onTextChange(value: String) {
        if (value.length <= InputValidator.MAX_MESSAGE_LENGTH) _composer.update { it.copy(text = value, error = null) }
    }

    fun send() {
        val text = _composer.value.text.trim()
        if (!InputValidator.isValidMessage(text)) return
        _composer.value = ComposerState()
        launchReportingErrors { chats.sendText(peerId, text) }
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
}
