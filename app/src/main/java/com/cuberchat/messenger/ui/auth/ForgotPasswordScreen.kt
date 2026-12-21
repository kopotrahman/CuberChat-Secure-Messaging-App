package com.cuberchat.messenger.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cuberchat.messenger.R

/** Asks for the email, then for the emailed code and a new password. */
@Composable
fun ForgotPasswordScreen(state: PasswordResetUiState, viewModel: PasswordResetViewModel) {
    BackHandler(onBack = viewModel::back)
    val enterCode = state.step == ResetStep.EnterCode
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(R.string.reset_title), style = MaterialTheme.typography.headlineMedium)
            Text(
                text = if (enterCode) {
                    stringResource(R.string.reset_code_sent, state.email.trim())
                } else {
                    stringResource(R.string.reset_email_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (enterCode) CodeFields(state, viewModel) else EmailField(state, viewModel)
            state.formError?.let {
                Text(text = stringResource(it), color = MaterialTheme.colorScheme.error)
            }
            SubmitButton(
                text = if (enterCode) R.string.reset_submit else R.string.reset_send_code,
                isSubmitting = state.isSubmitting,
                onClick = if (enterCode) viewModel::confirm else viewModel::sendCode,
            )
            if (enterCode) {
                TextButton(
                    onClick = viewModel::sendCode,
                    enabled = !state.isSubmitting && state.resendInSeconds == 0,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(
                        if (state.resendInSeconds > 0) {
                            stringResource(R.string.reset_resend_in, state.resendInSeconds)
                        } else {
                            stringResource(R.string.reset_resend)
                        },
                    )
                }
            }
            TextButton(onClick = viewModel::close, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.reset_back_to_sign_in))
            }
        }
    }
}

@Composable
private fun EmailField(state: PasswordResetUiState, viewModel: PasswordResetViewModel) {
    AuthField(
        value = state.email,
        onValueChange = viewModel::onEmailChange,
        label = R.string.auth_email,
        error = state.emailError,
        enabled = !state.isSubmitting,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.sendCode() }),
    )
}

@Composable
private fun CodeFields(state: PasswordResetUiState, viewModel: PasswordResetViewModel) {
    AuthField(
        value = state.code,
        onValueChange = viewModel::onCodeChange,
        label = R.string.reset_code,
        error = state.codeError,
        enabled = !state.isSubmitting,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
    )
    AuthField(
        value = state.newPassword,
        onValueChange = viewModel::onPasswordChange,
        label = R.string.reset_new_password,
        error = state.passwordError,
        enabled = !state.isSubmitting,
        isPassword = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.confirm() }),
    )
}
