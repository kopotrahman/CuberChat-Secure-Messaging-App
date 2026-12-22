package com.cuberchat.messenger.ui.privacy

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.PinDots
import com.cuberchat.messenger.ui.common.PinPad
import com.cuberchat.messenger.ui.common.authenticateWithBiometric
import com.cuberchat.messenger.ui.lock.LockHeader
import com.cuberchat.messenger.ui.theme.CipherColors
import kotlinx.coroutines.launch

@Composable
fun ChatVisibilityScreen(onBack: () -> Unit, viewModel: ChatVisibilityViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back), tint = CipherColors.TextPrimary)
            }
            Text(stringResource(R.string.visibility_title), style = MaterialTheme.typography.titleLarge, color = CipherColors.TextPrimary)
        }
        if (state.opened) VisibleChats(state, viewModel) else PinStep(state, viewModel)
    }
}

@Composable
private fun PinStep(state: ChatVisibilityState, viewModel: ChatVisibilityViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LockHeader(stringResource(R.string.visibility_pin_title), stringResource(R.string.visibility_pin_body))
        PinDots(filled = state.entry.length, isError = state.error != null)
        Text(
            when {
                state.error != null -> stringResource(state.error)
                state.checking -> stringResource(R.string.lock_checking)
                else -> ""
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.error != null) MaterialTheme.colorScheme.error else CipherColors.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.height(20.dp),
        )
        PinPad(enabled = !state.checking, onDigit = viewModel::onDigit, onBackspace = viewModel::onBackspace)
    }
}

@Composable
private fun VisibleChats(state: ChatVisibilityState, viewModel: ChatVisibilityViewModel) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(stringResource(R.string.visibility_body), style = MaterialTheme.typography.bodyMedium, color = CipherColors.TextMuted)
        }
        state.error?.let { error -> item { Text(stringResource(error), color = MaterialTheme.colorScheme.error) } }
        item { BiometricCard(state, viewModel) }
        if (conversations.isEmpty()) item { EmptyState(stringResource(R.string.chats_empty)) }
        items(conversations, key = { it.peerId }) { chat ->
            ChatSwitch(chat, checked = chat.peerId in shown, onChange = { viewModel.setShown(chat.peerId, it) })
        }
    }
}

@Composable
private fun ChatSwitch(chat: ConversationSummary, checked: Boolean, onChange: (Boolean) -> Unit) {
    CipherCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(chat.peerName, chat.peerVerified, photo = chat.peerPhoto)
            Text(
                chat.peerName,
                style = MaterialTheme.typography.titleMedium,
                color = CipherColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CipherSwitch(checked = checked, enabled = true, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun BiometricCard(state: ChatVisibilityState, viewModel: ChatVisibilityViewModel) {
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.setup_biometric_prompt)
    val cancel = stringResource(R.string.cancel)
    CipherCard(Modifier.fillMaxWidth()) {
        SettingRow(
            icon = R.drawable.ic_fingerprint,
            title = stringResource(R.string.visibility_biometric),
            subtitle = stringResource(
                if (viewModel.biometricAvailable) R.string.visibility_biometric_body else R.string.privacy_biometric_unavailable,
            ),
        ) {
            CipherSwitch(
                checked = state.biometricsOpenDecoy,
                enabled = viewModel.biometricAvailable,
                onCheckedChange = { enable ->
                    if (!enable) {
                        viewModel.disableBiometric()
                    } else {
                        val cipher = viewModel.prepareBiometricCipher()
                        if (activity != null && cipher != null) {
                            scope.launch {
                                activity.authenticateWithBiometric(cipher, title, cancel)?.let(viewModel::onBiometricAuthenticated)
                            }
                        }
                    }
                },
            )
        }
    }
}
