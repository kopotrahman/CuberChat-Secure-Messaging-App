package com.cuberchat.messenger.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.PinDots
import com.cuberchat.messenger.ui.common.PinPad
import com.cuberchat.messenger.ui.lock.LockHeader
import com.cuberchat.messenger.ui.theme.CipherColors

@Composable
fun PinSetupScreen(viewModel: PinSetupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Surface(modifier = Modifier.fillMaxSize(), color = CipherColors.Canvas) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            when (state.step) {
                SetupStep.AskDuress -> Choice(
                    title = R.string.setup_duress_title,
                    body = R.string.setup_duress_body,
                    yes = R.string.setup_duress_yes,
                    no = R.string.setup_duress_no,
                    onChoose = viewModel::chooseDuress,
                )
                SetupStep.AskBiometric -> Choice(
                    title = R.string.setup_biometric_title,
                    body = R.string.setup_biometric_body,
                    yes = R.string.setup_biometric_yes,
                    no = R.string.setup_biometric_no,
                    onChoose = viewModel::chooseBiometric,
                )
                SetupStep.Creating -> {
                    LockHeader(title = stringResource(R.string.setup_creating), subtitle = stringResource(R.string.setup_creating_body))
                    CircularProgressIndicator(color = CipherColors.EmeraldBright)
                }
                else -> {
                    LockHeader(title = stringResource(titleFor(state.step)), subtitle = stringResource(subtitleFor(state.step)))
                    PinDots(filled = state.entry.length, isError = state.error != null)
                    Text(
                        text = state.error?.let { stringResource(it) } ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.height(20.dp),
                    )
                    PinPad(enabled = true, onDigit = viewModel::onDigit, onBackspace = viewModel::onBackspace)
                }
            }
        }
    }
}

@Composable
private fun Choice(title: Int, body: Int, yes: Int, no: Int, onChoose: (Boolean) -> Unit) {
    LockHeader(title = stringResource(title), subtitle = null)
    CipherCard(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = CipherColors.TextMuted, textAlign = TextAlign.Start)
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = { onChoose(true) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(yes)) }
    OutlinedButton(onClick = { onChoose(false) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(no)) }
}

private fun titleFor(step: SetupStep) = when (step) {
    SetupStep.ConfirmPin -> R.string.setup_confirm_pin
    SetupStep.EnterDuress -> R.string.setup_enter_duress
    SetupStep.ConfirmDuress -> R.string.setup_confirm_duress
    else -> R.string.setup_create_pin
}

private fun subtitleFor(step: SetupStep) = when (step) {
    SetupStep.EnterDuress, SetupStep.ConfirmDuress -> R.string.setup_duress_subtitle
    else -> R.string.setup_pin_subtitle
}
