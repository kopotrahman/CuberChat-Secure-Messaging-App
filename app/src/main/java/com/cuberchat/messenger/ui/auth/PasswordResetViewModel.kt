package com.cuberchat.messenger.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.repository.PasswordResetRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.cuberchat.messenger.ui.common.toMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ResetStep { Closed, EnterEmail, EnterCode, Done }

data class PasswordResetUiState(
    val step: ResetStep = ResetStep.Closed,
    val email: String = "",
    val code: String = "",
    val newPassword: String = "",
    @StringRes val emailError: Int? = null,
    @StringRes val codeError: Int? = null,
    @StringRes val passwordError: Int? = null,
    @StringRes val formError: Int? = null,
    val isSubmitting: Boolean = false,
    /** Seconds until another code can be requested; 0 = now. */
    val resendInSeconds: Int = 0,
)

/** "Forgot password?" flow: email -> code and new password -> back to sign in. */
@HiltViewModel
class PasswordResetViewModel @Inject constructor(
    private val repository: PasswordResetRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PasswordResetUiState())
    val state: StateFlow<PasswordResetUiState> = _state.asStateFlow()

    private var request: Job? = null
    private var countdown: Job? = null

    fun open(email: String) = reset(PasswordResetUiState(step = ResetStep.EnterEmail, email = email.trim()))

    /** Also wipes the typed code and password from memory. */
    fun close() = reset(PasswordResetUiState())

    /** From the code step back to the email step; from there, out of the flow. */
    fun back() {
        val current = _state.value
        if (current.step == ResetStep.EnterCode) open(current.email) else close()
    }

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onCodeChange(value: String) = _state.update {
        it.copy(code = value.filter { c -> c in '0'..'9' }.take(CODE_LENGTH), codeError = null, formError = null)
    }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(newPassword = value, passwordError = null, formError = null) }

    /** Requests the first code, or another one from the code step. */
    fun sendCode() {
        val current = _state.value
        if (current.isSubmitting || current.resendInSeconds > 0) return
        if (!InputValidator.isValidEmail(current.email)) {
            _state.update { it.copy(emailError = R.string.error_email_invalid) }
            return
        }
        submit {
            repository.requestCode(current.email)
            _state.update { it.copy(step = ResetStep.EnterCode, code = "", codeError = null) }
            startCountdown()
        }
    }

    fun confirm() {
        val current = _state.value
        if (current.isSubmitting) return
        val codeError = R.string.error_code_incomplete.takeIf { current.code.length != CODE_LENGTH }
        val passwordError =
            R.string.error_password_short.takeUnless { InputValidator.isValidPassword(current.newPassword) }
        _state.update { it.copy(codeError = codeError, passwordError = passwordError) }
        if (codeError != null || passwordError != null) return
        submit {
            repository.confirm(current.email, current.code, current.newPassword)
            countdown?.cancel()
            _state.value = PasswordResetUiState(step = ResetStep.Done, email = current.email)
        }
    }

    private fun submit(block: suspend () -> Unit) {
        _state.update { it.copy(isSubmitting = true, formError = null) }
        request = viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(isSubmitting = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isSubmitting = false, formError = e.toMessageRes()) }
            }
        }
    }

    private fun startCountdown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (seconds in RESEND_SECONDS downTo 0) {
                _state.update { it.copy(resendInSeconds = seconds) }
                delay(1_000)
            }
        }
    }

    private fun reset(state: PasswordResetUiState) {
        request?.cancel()
        countdown?.cancel()
        _state.value = state
    }

    companion object {
        const val CODE_LENGTH = 6

        /** Matches RESEND_COOLDOWN_MS in the relay, which silently ignores earlier requests. */
        const val RESEND_SECONDS = 60
    }
}
