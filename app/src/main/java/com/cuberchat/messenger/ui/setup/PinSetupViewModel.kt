package com.cuberchat.messenger.ui.setup

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.PIN_LENGTH
import com.cuberchat.messenger.vault.BiometricEnrollment
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

enum class SetupStep { EnterPin, ConfirmPin, AskDuress, EnterDuress, ConfirmDuress, AskBiometric, Creating }

data class PinSetupState(
    val step: SetupStep = SetupStep.EnterPin,
    val entry: String = "",
    @StringRes val error: Int? = null,
    val biometricAvailable: Boolean = false,
)

/**
 * First-run flow: real PIN (twice), optional duress PIN (twice), biometric
 * choice, then vault creation (two PBKDF2 runs, so it takes a moment).
 */
@HiltViewModel
class PinSetupViewModel @Inject constructor(
    private val vault: VaultManager,
    private val enrollment: BiometricEnrollment,
) : ViewModel() {

    private val _state = MutableStateFlow(PinSetupState(biometricAvailable = enrollment.isAvailable()))
    val state: StateFlow<PinSetupState> = _state.asStateFlow()

    private var realPin: String? = null
    private var firstEntry: String? = null
    private var duressPin: String? = null

    fun onDigit(digit: Char) {
        val current = _state.value
        if (current.entry.length >= PIN_LENGTH || current.step !in ENTRY_STEPS) return
        val entry = current.entry + digit
        _state.update { it.copy(entry = entry, error = null) }
        if (entry.length == PIN_LENGTH) onPinComplete(current.step, entry)
    }

    fun onBackspace() = _state.update { it.copy(entry = it.entry.dropLast(1)) }

    fun chooseDuress(enable: Boolean) {
        _state.update { it.copy(step = if (enable) SetupStep.EnterDuress else nextAfterDuress()) }
        if (!enable) maybeCreate()
    }

    fun chooseBiometric(enable: Boolean) {
        enrollment.offerAfterSetup = enable
        create()
    }

    private fun onPinComplete(step: SetupStep, pin: String) {
        when (step) {
            SetupStep.EnterPin -> advance(SetupStep.ConfirmPin) { firstEntry = pin }
            SetupStep.ConfirmPin -> if (pin == firstEntry) {
                advance(SetupStep.AskDuress) { realPin = pin }
            } else {
                fail(SetupStep.EnterPin, R.string.setup_pins_mismatch)
            }
            SetupStep.EnterDuress -> if (pin == realPin) {
                fail(SetupStep.EnterDuress, R.string.setup_duress_same)
            } else {
                advance(SetupStep.ConfirmDuress) { firstEntry = pin }
            }
            SetupStep.ConfirmDuress -> if (pin == firstEntry) {
                duressPin = pin
                advance(nextAfterDuress()) {}
                maybeCreate()
            } else {
                fail(SetupStep.EnterDuress, R.string.setup_pins_mismatch)
            }
            else -> Unit
        }
    }

    private fun nextAfterDuress() = if (_state.value.biometricAvailable) SetupStep.AskBiometric else SetupStep.Creating

    private fun maybeCreate() {
        if (_state.value.step == SetupStep.Creating) create()
    }

    private fun create() {
        val pin = realPin ?: return
        _state.update { it.copy(step = SetupStep.Creating, entry = "") }
        viewModelScope.launch {
            runCatching { vault.setUp(pin, duressPin) }
                .onFailure {
                    Timber.w("Vault setup failed: %s", it.javaClass.simpleName)
                    realPin = null
                    duressPin = null
                    _state.value = PinSetupState(error = R.string.error_unknown, biometricAvailable = enrollment.isAvailable())
                }
            // On success the root switches to the app; clear secrets from this ViewModel.
            realPin = null
            duressPin = null
            firstEntry = null
        }
    }

    private inline fun advance(step: SetupStep, block: () -> Unit) {
        block()
        _state.update { it.copy(step = step, entry = "") }
    }

    private fun fail(step: SetupStep, @StringRes error: Int) {
        firstEntry = null
        _state.update { it.copy(step = step, entry = "", error = error) }
    }

    private companion object {
        val ENTRY_STEPS = setOf(SetupStep.EnterPin, SetupStep.ConfirmPin, SetupStep.EnterDuress, SetupStep.ConfirmDuress)
    }
}
