package com.cuberchat.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.DisappearingTimer
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.ui.call.rememberCallPermissionRequest
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.timerLabel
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
    val requestCallPermissions = rememberCallPermissionRequest()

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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(painterResource(R.drawable.ic_lock), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(11.dp))
                                Text(
                                    stringResource(if (contact?.verified == true) R.string.chat_verified else R.string.e2ee_label),
                                    style = MonoType.small,
                                    color = CipherColors.EmeraldBright,
                                )
                            }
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
                onTextChange = viewModel::onTextChange,
                onSend = viewModel::send,
                onTimerSelected = viewModel::setTimer,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val list = messages) {
                null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = CipherColors.EmeraldBright)
                else -> MessageList(list, now, peerName, onRetry = viewModel::retry)
            }
        }
    }
}

@Composable
private fun MessageList(messages: List<ChatMessage>, now: Long, peerName: String, onRetry: (String) -> Unit) {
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
                MessageKind.TEXT -> MessageBubble(message, now, onRetry = { onRetry(message.id) })
            }
        }
    }
}

@Composable
private fun Composer(
    state: ComposerState,
    timerSeconds: Long,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onTimerSelected: (Long) -> Unit,
) {
    Column(
        Modifier.navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_shield), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(12.dp))
            Text(stringResource(R.string.chat_flag_secure), style = MonoType.small, color = CipherColors.TextMuted)
        }
        Surface(shape = CircleShape, color = CipherColors.Container, border = BorderStroke(1.dp, CipherColors.GhostStroke)) {
            Row(Modifier.padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = state.text,
                    onValueChange = onTextChange,
                    placeholder = { Text(stringResource(R.string.chat_input_hint), color = CipherColors.TextMuted) },
                    maxLines = 5,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = CipherColors.Signal,
                    ),
                    modifier = Modifier.weight(1f),
                )
                TimerButton(timerSeconds, onTimerSelected)
                Surface(
                    onClick = onSend,
                    enabled = state.canSend,
                    shape = CircleShape,
                    color = if (state.canSend) CipherColors.Emerald else CipherColors.ContainerHighest,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_send), stringResource(R.string.chat_send), tint = CipherColors.Canvas)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerButton(timerSeconds: Long, onTimerSelected: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = CircleShape,
            color = CipherColors.ContainerHigh,
            modifier = Modifier.padding(end = 6.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val tint = if (timerSeconds > 0) CipherColors.EmeraldBright else CipherColors.TextMuted
                Icon(painterResource(R.drawable.ic_timer), stringResource(R.string.chat_timer), tint = tint, modifier = Modifier.size(16.dp))
                Text(timerLabel(timerSeconds), style = MonoType.medium, color = tint)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                stringResource(R.string.chat_timer_menu_title),
                style = MonoType.medium,
                color = CipherColors.EmeraldBright,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DisappearingTimer.OPTIONS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(timerLabel(option)) },
                    onClick = {
                        expanded = false
                        if (option != timerSeconds) onTimerSelected(option)
                    },
                )
            }
        }
    }
}

private fun callTint(enabled: Boolean): Color = if (enabled) CipherColors.TextPrimary else CipherColors.TextMuted.copy(alpha = 0.5f)
