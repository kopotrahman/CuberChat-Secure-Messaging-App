package com.cuberchat.messenger.ui.privacy

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.PIN_LENGTH
import com.cuberchat.messenger.vault.ChangePinResult
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChangePinStep { Current, New, Confirm, Saving, Done }

data class ChangePinState(
    val step: ChangePinStep = ChangePinStep.Current,
    val entry: String = "",
    @StringRes val error: Int? = null,
)

/** Changes the PIN of whichever vault is open; identical behaviour in both vaults. */
@HiltViewModel
class ChangePinViewModel @Inject constructor(private val vault: VaultManager) : ViewModel() {

    private val _state = MutableStateFlow(ChangePinState())
    val state: StateFlow<ChangePinState> = _state.asStateFlow()

    private var currentPin: String? = null
    private var newPin: String? = null

    fun onDigit(digit: Char) {
        val s = _state.value
        if (s.entry.length >= PIN_LENGTH || s.step !in setOf(ChangePinStep.Current, ChangePinStep.New, ChangePinStep.Confirm)) return
        val entry = s.entry + digit
        _state.update { it.copy(entry = entry, error = null) }
        if (entry.length < PIN_LENGTH) return
        when (s.step) {
            ChangePinStep.Current -> { currentPin = entry; next(ChangePinStep.New) }
            ChangePinStep.New -> if (entry == currentPin) fail(ChangePinStep.New, R.string.change_pin_same) else { newPin = entry; next(ChangePinStep.Confirm) }
            ChangePinStep.Confirm -> if (entry == newPin) save() else fail(ChangePinStep.New, R.string.setup_pins_mismatch)
            else -> Unit
        }
    }

    fun onBackspace() = _state.update { it.copy(entry = it.entry.dropLast(1)) }

    private fun save() {
        val current = currentPin ?: return
        val new = newPin ?: return
        _state.update { it.copy(step = ChangePinStep.Saving, entry = "") }
        viewModelScope.launch {
            val result = vault.changePin(current, new)
            currentPin = null
            newPin = null
            when (result) {
                ChangePinResult.Success -> _state.update { it.copy(step = ChangePinStep.Done) }
                ChangePinResult.WrongCurrentPin -> fail(ChangePinStep.Current, R.string.change_pin_wrong_current)
                ChangePinResult.PinUnavailable -> fail(ChangePinStep.Current, R.string.change_pin_unavailable)
                ChangePinResult.LockedOut -> fail(ChangePinStep.Current, R.string.change_pin_locked_out)
            }
        }
    }

    private fun next(step: ChangePinStep) = _state.update { it.copy(step = step, entry = "") }

    private fun fail(step: ChangePinStep, @StringRes error: Int) = _state.update { ChangePinState(step = step, error = error) }
}
