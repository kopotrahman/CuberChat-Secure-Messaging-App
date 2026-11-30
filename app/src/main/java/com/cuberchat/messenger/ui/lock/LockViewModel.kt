package com.cuberchat.messenger.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.ui.common.PIN_LENGTH
import com.cuberchat.messenger.vault.BiometricVaultKey
import com.cuberchat.messenger.vault.UnlockResult
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.crypto.Cipher
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LockState(
    val entry: String = "",
    val checking: Boolean = false,
    val wrongPin: Boolean = false,
    /** Seconds until the next attempt is allowed; 0 = no lockout. */
    val lockoutSeconds: Long = 0,
    val biometricEnabled: Boolean = false,
)

/** PIN entry tries both vault slots; the screen never learns which one opened. */
@HiltViewModel
class LockViewModel @Inject constructor(
    private val vault: VaultManager,
    private val biometric: BiometricVaultKey,
) : ViewModel() {

    private val _state = MutableStateFlow(LockState(biometricEnabled = biometric.isEnabled()))
    val state: StateFlow<LockState> = _state.asStateFlow()
    private var countdown: Job? = null

    fun onDigit(digit: Char) {
        val current = _state.value
        if (current.checking || current.lockoutSeconds > 0 || current.entry.length >= PIN_LENGTH) return
        val entry = current.entry + digit
        _state.update { it.copy(entry = entry, wrongPin = false) }
        if (entry.length == PIN_LENGTH) submit(entry)
    }

    fun onBackspace() = _state.update { it.copy(entry = it.entry.dropLast(1)) }

    /** A DECRYPT cipher for BiometricPrompt, or null if biometric unlock is unavailable. */
    fun biometricCipher(): Cipher? = biometric.decryptCipher().also {
        if (it == null) _state.update { s -> s.copy(biometricEnabled = false) }
    }

    fun onBiometricAuthenticated(cipher: Cipher) {
        viewModelScope.launch {
            val payload = runCatching { biometric.open(cipher) }.getOrNull() ?: return@launch
            vault.unlockWithPayload(payload)
        }
    }

    private fun submit(pin: String) {
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            when (val result = vault.unlock(pin)) {
                UnlockResult.Success -> _state.update { it.copy(entry = "", checking = false) }
                is UnlockResult.WrongPin -> {
                    _state.update { it.copy(entry = "", checking = false, wrongPin = true) }
                    startCountdown(result.lockoutMs)
                }
                is UnlockResult.LockedOut -> {
                    _state.update { it.copy(entry = "", checking = false) }
                    startCountdown(result.remainingMs)
                }
            }
        }
    }

    private fun startCountdown(ms: Long) {
        if (ms <= 0) return
        countdown?.cancel()
        countdown = viewModelScope.launch {
            var remaining = (ms + 999) / 1000
            while (remaining > 0) {
                _state.update { it.copy(lockoutSeconds = remaining) }
                delay(1_000)
                remaining--
            }
            _state.update { it.copy(lockoutSeconds = 0) }
        }
    }
}
