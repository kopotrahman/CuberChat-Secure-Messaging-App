package com.cuberchat.messenger.ui.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R

@Composable
fun AuthScreen(
    viewModel: AuthViewModel = hiltViewModel(),
    resetViewModel: PasswordResetViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reset by resetViewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(reset.step) {
        if (reset.step == ResetStep.Done) {
            viewModel.onPasswordReset(reset.email)
            resetViewModel.close()
        }
    }
    if (reset.step == ResetStep.EnterEmail || reset.step == ResetStep.EnterCode) {
        ForgotPasswordScreen(reset, resetViewModel)
        return
    }
    AuthContent(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onDisplayNameChange = viewModel::onDisplayNameChange,
        onSubmit = viewModel::submit,
        onToggleMode = viewModel::toggleMode,
        onForgotPassword = { resetViewModel.open(state.email) },
    )
}

@Composable
private fun AuthContent(
    state: AuthUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onToggleMode: () -> Unit,
    onForgotPassword: () -> Unit,
) {
    val isSignUp = state.mode == AuthMode.SignUp
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
            Text(
                text = stringResource(if (isSignUp) R.string.auth_title_sign_up else R.string.auth_title_sign_in),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isSignUp) {
                AuthField(
                    value = state.displayName,
                    onValueChange = onDisplayNameChange,
                    label = R.string.auth_display_name,
                    error = state.displayNameError,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }
            AuthField(
                value = state.email,
                onValueChange = onEmailChange,
                label = R.string.auth_email,
                error = state.emailError,
                enabled = !state.isSubmitting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            AuthField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = R.string.auth_password,
                error = state.passwordError,
                enabled = !state.isSubmitting,
                isPassword = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            )

            if (!isSignUp) {
                TextButton(
                    onClick = onForgotPassword,
                    enabled = !state.isSubmitting,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(stringResource(R.string.auth_forgot_password))
                }
            }

            state.notice?.let {
                Text(text = stringResource(it), color = MaterialTheme.colorScheme.primary)
            }
            state.formError?.let {
                Text(text = stringResource(it), color = MaterialTheme.colorScheme.error)
            }

            SubmitButton(
                text = if (isSignUp) R.string.auth_submit_sign_up else R.string.auth_submit_sign_in,
                isSubmitting = state.isSubmitting,
                onClick = onSubmit,
            )
            TextButton(
                onClick = onToggleMode,
                enabled = !state.isSubmitting,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(if (isSignUp) R.string.auth_switch_to_sign_in else R.string.auth_switch_to_sign_up))
            }
        }
    }
}

/** Full-width primary button that shows a spinner while the request runs. */
@Composable
internal fun SubmitButton(@StringRes text: Int, isSubmitting: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !isSubmitting,
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        if (isSubmitting) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(text))
        }
    }
}

@Composable
internal fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    error: Int?,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isPassword: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it)) } },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = Modifier.fillMaxWidth(),
    )
}
