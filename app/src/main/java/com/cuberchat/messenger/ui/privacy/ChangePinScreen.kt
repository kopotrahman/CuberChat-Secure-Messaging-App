package com.cuberchat.messenger.ui.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.PinDots
import com.cuberchat.messenger.ui.common.PinPad
import com.cuberchat.messenger.ui.lock.LockHeader
import com.cuberchat.messenger.ui.theme.CipherColors

@Composable
fun ChangePinScreen(onDone: () -> Unit, viewModel: ChangePinViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.step) { if (state.step == ChangePinStep.Done) onDone() }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val title = when (state.step) {
            ChangePinStep.Current -> R.string.change_pin_current
            ChangePinStep.New -> R.string.change_pin_new
            else -> R.string.change_pin_confirm
        }
        LockHeader(title = stringResource(title), subtitle = null)
        if (state.step == ChangePinStep.Saving || state.step == ChangePinStep.Done) {
            CircularProgressIndicator(color = CipherColors.EmeraldBright)
        } else {
            PinDots(filled = state.entry.length, isError = state.error != null)
            Text(
                state.error?.let { stringResource(it) } ?: "",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.height(20.dp),
            )
            PinPad(enabled = true, onDigit = viewModel::onDigit, onBackspace = viewModel::onBackspace)
        }
    }
}
