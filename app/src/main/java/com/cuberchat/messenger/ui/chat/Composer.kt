package com.cuberchat.messenger.ui.chat

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.DisappearingTimer
import com.cuberchat.messenger.ui.common.formatCallDuration
import com.cuberchat.messenger.ui.common.timerLabel
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

/** The message box: text, attachments, disappearing timer, and a voice note recorder. */
@Composable
fun Composer(
    state: ComposerState,
    timerSeconds: Long,
    canRecord: Boolean,
    attachments: AttachmentActions,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancelRecording: () -> Unit,
    onSendRecording: () -> Unit,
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
            Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.recordingMs != null) {
                    RecordingRow(state.recordingMs, onCancelRecording, Modifier.weight(1f))
                    RoundAction(R.drawable.ic_send, stringResource(R.string.chat_send), enabled = true, onClick = onSendRecording)
                } else {
                    AttachButton(state.isPreparing, attachments)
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
                    if (state.text.isBlank()) {
                        RoundAction(R.drawable.ic_mic, stringResource(R.string.chat_record), enabled = canRecord, onClick = attachments.record)
                    } else {
                        RoundAction(R.drawable.ic_send, stringResource(R.string.chat_send), enabled = state.canSend, onClick = onSend)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingRow(elapsedMs: Long, onCancel: () -> Unit, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton(onClick = onCancel) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.chat_record_cancel), tint = CipherColors.TextMuted)
        }
        Box(Modifier.size(10.dp).background(CipherColors.Danger, CircleShape))
        Text(stringResource(R.string.chat_recording, formatCallDuration(elapsedMs / 1000)), color = CipherColors.TextPrimary)
    }
}

@Composable
private fun RoundAction(@DrawableRes icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) CipherColors.Emerald else CipherColors.ContainerHighest,
        modifier = Modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = CipherColors.Canvas) }
    }
}

/** Photo and location. Shows progress while one is being prepared. */
@Composable
private fun AttachButton(isPreparing: Boolean, actions: AttachmentActions) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = !isPreparing) {
            if (isPreparing) {
                CircularProgressIndicator(Modifier.size(20.dp), color = CipherColors.EmeraldBright, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.chat_attach), tint = CipherColors.EmeraldBright)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_photo)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_image), null) },
                onClick = { expanded = false; actions.pickPhoto() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_location)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_location), null) },
                onClick = { expanded = false; actions.shareLocation() },
            )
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
