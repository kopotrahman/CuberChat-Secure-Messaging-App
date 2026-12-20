package com.cuberchat.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.ui.common.formatCallDuration
import com.cuberchat.messenger.ui.common.formatCountdown
import com.cuberchat.messenger.ui.common.formatMessageTime
import com.cuberchat.messenger.ui.common.timerLabel
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

@Composable
fun MessageBubble(message: ChatMessage, now: Long, onRetry: () -> Unit) {
    val mine = message.isOutgoing
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (mine) CipherColors.OutgoingBubble else CipherColors.Container,
            border = BorderStroke(1.dp, if (mine) CipherColors.Emerald.copy(alpha = 0.35f) else CipherColors.GhostStroke),
            shape = RoundedCornerShape(
                topStart = if (mine) 16.dp else 4.dp,
                topEnd = 16.dp,
                bottomStart = 16.dp,
                bottomEnd = if (mine) 4.dp else 16.dp,
            ),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .then(if (message.status == MessageStatus.FAILED) Modifier.clickable(onClick = onRetry) else Modifier),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message.text, style = MaterialTheme.typography.bodyLarge, color = CipherColors.TextPrimary)
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    message.expiresAt?.let { CountdownChip(it - now) }
                    Text(formatMessageTime(message.sentAt), style = MonoType.medium, color = CipherColors.TextMuted)
                    if (mine) StatusTick(message.status)
                }
                if (message.status == MessageStatus.FAILED) {
                    Text(stringResource(R.string.chat_tap_to_retry), style = MonoType.small, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Pending clock, single tick (sent), double tick (delivered), blue double tick (read), or error. */
@Composable
fun StatusTick(status: MessageStatus) {
    val (icon, tint, description) = when (status) {
        MessageStatus.PENDING -> Triple(R.drawable.ic_schedule, CipherColors.TextMuted, R.string.status_pending)
        MessageStatus.FAILED -> Triple(R.drawable.ic_error, MaterialTheme.colorScheme.error, R.string.status_failed)
        MessageStatus.SENT -> Triple(R.drawable.ic_check, CipherColors.TextMuted, R.string.status_sent)
        MessageStatus.DELIVERED -> Triple(R.drawable.ic_done_all, CipherColors.TextMuted, R.string.status_delivered)
        MessageStatus.READ -> Triple(R.drawable.ic_done_all, CipherColors.ReadTick, R.string.status_read)
    }
    Icon(painterResource(icon), contentDescription = stringResource(description), tint = tint, modifier = Modifier.size(16.dp))
}

@Composable
private fun CountdownChip(remainingMs: Long) {
    Surface(shape = CircleShape, color = CipherColors.ContainerLowest) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(painterResource(R.drawable.ic_timer), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(11.dp))
            Text(formatCountdown(remainingMs), style = MonoType.small, color = CipherColors.EmeraldBright)
        }
    }
}

/** Centered notice for key changes, timer changes, calls and undecryptable messages. */
@Composable
fun SystemNotice(code: String, peerName: String) {
    val text = when (val event = SystemEvents.parse(code)) {
        SystemEvents.Event.KeyChanged -> stringResource(R.string.system_key_changed, peerName)
        SystemEvents.Event.Undecryptable -> stringResource(R.string.system_undecryptable)
        is SystemEvents.Event.TimerChanged -> {
            val label = timerLabel(event.seconds)
            when {
                event.seconds == 0L && event.byMe -> stringResource(R.string.system_timer_off_me)
                event.seconds == 0L -> stringResource(R.string.system_timer_off_peer, peerName)
                event.byMe -> stringResource(R.string.system_timer_me, label)
                else -> stringResource(R.string.system_timer_peer, peerName, label)
            }
        }
        is SystemEvents.Event.Call -> callNoticeText(event)
        SystemEvents.Event.Unknown -> return
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = CipherColors.ContainerHigh) {
            Text(
                text,
                style = MonoType.medium,
                color = CipherColors.TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** "Outgoing video call · 2:31", "Missed audio call", "Outgoing audio call · no answer". */
@Composable
private fun callNoticeText(event: SystemEvents.Event.Call): String {
    val duration = event.durationSeconds
    val kind = stringResource(if (event.video) R.string.call_kind_video else R.string.call_kind_audio)
    return when {
        duration != null && event.outgoing -> stringResource(R.string.system_call_outgoing, kind, formatCallDuration(duration))
        duration != null -> stringResource(R.string.system_call_incoming, kind, formatCallDuration(duration))
        event.outgoing -> stringResource(R.string.system_call_unanswered, kind)
        else -> stringResource(R.string.system_call_missed, kind)
    }
}
