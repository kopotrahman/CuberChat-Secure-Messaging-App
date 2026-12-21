package com.cuberchat.messenger.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.cuberchat.messenger.ui.common.toMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode { SignIn, SignUp }

data class AuthUiState(
    val mode: AuthMode = AuthMode.SignIn,
    val email: String = "",
    val password: String = "",
    val displayName: String = "",
    @StringRes val emailError: Int? = null,
    @StringRes val passwordError: Int? = null,
    @StringRes val displayNameError: Int? = null,
    @StringRes val formError: Int? = null,
    /** Neutral message above the button, e.g. after a password reset. */
    @StringRes val notice: Int? = null,
    val isSubmitting: Boolean = false,
)

/**
 * Sign in / sign up form. On success nothing is emitted here: the session flow
 * in [com.cuberchat.messenger.ui.SessionViewModel] switches the app to the signed-in graph.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, formError = null) }

    fun onDisplayNameChange(value: String) =
        _state.update { it.copy(displayName = value, displayNameError = null, formError = null) }

    fun toggleMode() = _state.update {
        AuthUiState(mode = if (it.mode == AuthMode.SignIn) AuthMode.SignUp else AuthMode.SignIn, email = it.email)
    }

    fun onPasswordReset(email: String) {
        _state.value = AuthUiState(email = email, notice = R.string.auth_password_changed)
    }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting) return

        val validated = validate(current)
        _state.value = validated
        if (validated.emailError != null || validated.passwordError != null || validated.displayNameError != null) {
            return
        }

        _state.update { it.copy(isSubmitting = true, formError = null, notice = null) }
        viewModelScope.launch {
            try {
                when (current.mode) {
                    AuthMode.SignIn -> authRepository.signIn(current.email, current.password)
                    AuthMode.SignUp -> authRepository.signUp(current.email, current.password, current.displayName)
                }
                _state.update { it.copy(isSubmitting = false, password = "") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isSubmitting = false, formError = e.toMessageRes()) }
            }
        }
    }

    private fun validate(state: AuthUiState): AuthUiState = state.copy(
        emailError = R.string.error_email_invalid.takeUnless { InputValidator.isValidEmail(state.email) },
        passwordError = R.string.error_password_short.takeUnless {
            // Sign-in accepts any non-empty password; length rules apply to new passwords only.
            if (state.mode == AuthMode.SignUp) InputValidator.isValidPassword(state.password) else state.password.isNotEmpty()
        },
        displayNameError = R.string.error_display_name_blank.takeUnless {
            state.mode == AuthMode.SignIn || InputValidator.isValidDisplayName(state.displayName)
        },
    )
}
