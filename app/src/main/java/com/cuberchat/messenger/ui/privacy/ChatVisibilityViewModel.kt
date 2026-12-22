package com.cuberchat.messenger.ui.privacy

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.data.decoy.DecoyChats
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.domain.repository.ChatRepository
import com.cuberchat.messenger.ui.common.PIN_LENGTH
import com.cuberchat.messenger.ui.common.toMessageRes
import com.cuberchat.messenger.vault.BiometricEnrollment
import com.cuberchat.messenger.vault.UnlockResult
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.crypto.Cipher
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatVisibilityState(
    val entry: String = "",
    val checking: Boolean = false,
    /** True once the duress PIN was entered: the list can be edited. */
    val opened: Boolean = false,
    val biometricsOpenDecoy: Boolean = false,
    @StringRes val error: Int? = null,
)

/**
 * Chooses what the duress PIN shows. In the decoy the screen looks the same, but
 * every PIN is answered as wrong ([VaultManager.linkDecoy]).
 */
@HiltViewModel
class ChatVisibilityViewModel @Inject constructor(
    private val vault: VaultManager,
    private val decoyChats: DecoyChats,
    private val biometric: BiometricEnrollment,
    chats: ChatRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatVisibilityState())
    val state: StateFlow<ChatVisibilityState> = _state.asStateFlow()

    val conversations: StateFlow<List<ConversationSummary>> = chats.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shown: StateFlow<Set<String>> = decoyChats.observeShown()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val biometricAvailable: Boolean = biometric.isAvailable()

    fun onDigit(digit: Char) {
        val current = _state.value
        if (current.checking || current.entry.length >= PIN_LENGTH) return
        val entry = current.entry + digit
        _state.update { it.copy(entry = entry, error = null) }
        if (entry.length == PIN_LENGTH) submit(entry)
    }

    fun onBackspace() = _state.update { if (it.checking) it else it.copy(entry = it.entry.dropLast(1)) }

    fun setShown(peerId: String, shown: Boolean) = launchReportingErrors { decoyChats.setShown(peerId, shown) }

    fun prepareBiometricCipher(): Cipher? = runCatching { biometric.prepareCipher() }.getOrNull()

    fun onBiometricAuthenticated(cipher: Cipher) = launchReportingErrors {
        val enabled = biometric.enableForDecoy(cipher)
        _state.update { it.copy(biometricsOpenDecoy = enabled) }
    }

    fun disableBiometric() {
        biometric.disable()
        _state.update { it.copy(biometricsOpenDecoy = false) }
    }

    private fun submit(pin: String) {
        _state.update { it.copy(checking = true) }
        launchReportingErrors {
            val result = vault.linkDecoy(pin)
            val opensDecoy = result == UnlockResult.Success && biometric.opensDecoy()
            _state.update {
                it.copy(
                    entry = "",
                    checking = false,
                    opened = result == UnlockResult.Success,
                    biometricsOpenDecoy = opensDecoy,
                    error = when (result) {
                        UnlockResult.Success -> null
                        is UnlockResult.WrongPin -> R.string.change_pin_wrong_current
                        is UnlockResult.LockedOut -> R.string.change_pin_locked_out
                    },
                )
            }
        }
    }

    private fun launchReportingErrors(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(entry = "", checking = false, error = e.toMessageRes()) }
            }
        }
    }
}
