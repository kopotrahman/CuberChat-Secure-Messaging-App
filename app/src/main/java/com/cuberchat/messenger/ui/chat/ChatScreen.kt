package com.cuberchat.messenger.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.ActiveStatus
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.ui.call.rememberCallPermissionRequest
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.formatListTime
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onOpenSafetyNumber: (String) -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val contact by viewModel.contact.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val timer by viewModel.timerSeconds.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val peerName = contact?.displayName.orEmpty()
    val inCall by viewModel.inCall.collectAsStateWithLifecycle()
    val activeStatus by viewModel.activeStatus.collectAsStateWithLifecycle()
    val playback by viewModel.voicePlayback.collectAsStateWithLifecycle()
    val requestCallPermissions = rememberCallPermissionRequest()
    val attachmentActions = rememberAttachmentActions(
        onPickerOpening = viewModel::onPickerOpening,
        onPhoto = viewModel::sendPhoto,
        onLocation = viewModel::sendLocation,
        onRecord = viewModel::startRecording,
    )
    val attachments = AttachmentAccess(viewModel::attachment, playback, viewModel::voicePositionMs, viewModel::toggleVoice)

    // Nothing is recorded or played once the chat is no longer on screen.
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.stopAudio() } }

    // Read receipts only while the chat is actually visible.
    LaunchedEffect(messages, lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && messages != null) viewModel.markRead()
    }

    Scaffold(
        containerColor = CipherColors.Canvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CipherColors.Canvas),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back), tint = CipherColors.TextPrimary)
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Avatar(peerName, contact?.verified == true, size = 36.dp, photo = contact?.photo)
                        Column {
                            Text(
                                peerName,
                                style = MaterialTheme.typography.titleLarge,
                                color = CipherColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HeaderStatus(activeStatus, contact)
                        }
                    }
                },
                actions = {
                    val canCall = contact != null && !inCall
                    IconButton(onClick = { requestCallPermissions(false) { viewModel.startCall(video = false) } }, enabled = canCall) {
                        Icon(painterResource(R.drawable.ic_call), stringResource(R.string.call_voice), tint = callTint(canCall))
                    }
                    IconButton(onClick = { requestCallPermissions(true) { viewModel.startCall(video = true) } }, enabled = canCall) {
                        Icon(painterResource(R.drawable.ic_videocam), stringResource(R.string.call_video), tint = callTint(canCall))
                    }
                    IconButton(onClick = { onOpenSafetyNumber(viewModel.peerId) }) {
                        Icon(painterResource(R.drawable.ic_fingerprint), stringResource(R.string.safety_title), tint = CipherColors.TextPrimary)
                    }
                },
            )
        },
        bottomBar = {
            Composer(
                state = composer,
                timerSeconds = timer,
                canRecord = !inCall,
                attachments = attachmentActions,
                onTextChange = viewModel::onTextChange,
                onSend = viewModel::send,
                onCancelRecording = viewModel::cancelRecording,
                onSendRecording = viewModel::sendRecording,
                onTimerSelected = viewModel::setTimer,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val list = messages) {
                null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = CipherColors.EmeraldBright)
                else -> MessageList(list, now, peerName, attachments, onRetry = viewModel::retry)
            }
        }
    }
}

/** "Online" or "Last seen …" when the contact shares it, otherwise the encryption label. */
@Composable
private fun HeaderStatus(status: ActiveStatus?, contact: Contact?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(painterResource(R.drawable.ic_lock), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(11.dp))
        Text(
            when (status) {
                ActiveStatus.Online -> stringResource(R.string.chat_online)
                is ActiveStatus.LastSeen -> stringResource(R.string.chat_last_seen, formatListTime(status.at))
                null -> stringResource(if (contact?.verified == true) R.string.chat_verified else R.string.e2ee_label)
            },
            style = MonoType.small,
            color = if (status is ActiveStatus.LastSeen) CipherColors.TextMuted else CipherColors.EmeraldBright,
            maxLines = 1,
        )
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    now: Long,
    peerName: String,
    attachments: AttachmentAccess,
    onRetry: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            CipherCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(painterResource(R.drawable.ic_verified), null, tint = CipherColors.EmeraldBright)
                    Text(stringResource(R.string.chat_e2ee_banner), style = MaterialTheme.typography.bodyMedium, color = CipherColors.TextMuted)
                }
            }
        }
        if (messages.isEmpty()) item { EmptyState(stringResource(R.string.chat_empty)) }
        items(messages, key = { it.id }) { message ->
            when (message.kind) {
                MessageKind.SYSTEM -> SystemNotice(message.text, peerName)
                else -> MessageBubble(message, now, attachments, onRetry = { onRetry(message.id) })
            }
        }
    }
}

private fun callTint(enabled: Boolean): Color = if (enabled) CipherColors.TextPrimary else CipherColors.TextMuted.copy(alpha = 0.5f)
