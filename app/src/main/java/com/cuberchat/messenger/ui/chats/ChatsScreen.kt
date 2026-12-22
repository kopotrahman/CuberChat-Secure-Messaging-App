package com.cuberchat.messenger.ui.chats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.formatListTime
import com.cuberchat.messenger.ui.common.timerLabel
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

@Composable
fun ChatsScreen(
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    viewModel: ChatsViewModel = hiltViewModel(),
) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize()) {
        Column {
            ScreenTitle(stringResource(R.string.chats_title))
            when (val list = conversations) {
                null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CipherColors.EmeraldBright)
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(list, key = { it.conversationId }) { ConversationRow(it, onClick = { onOpenChat(it.peerId) }) }
                    item { EncryptionFooter(isEmpty = list.isEmpty()) }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onNewChat,
            icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
            text = { Text(stringResource(R.string.chats_new_chat)) },
            containerColor = CipherColors.EmeraldBright,
            contentColor = CipherColors.Canvas,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** Large title with the emerald "online" dot from the design. */
@Composable
fun ScreenTitle(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(CipherColors.EmeraldBright, CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.headlineMedium, color = CipherColors.TextPrimary)
    }
}

@Composable
private fun ConversationRow(conversation: ConversationSummary, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = CipherColors.ContainerLow,
        border = BorderStroke(1.dp, CipherColors.GhostStroke),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(conversation.peerName, conversation.peerVerified, photo = conversation.peerPhoto)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conversation.peerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = CipherColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (conversation.peerVerified) {
                        Spacer(Modifier.width(6.dp))
                        Icon(painterResource(R.drawable.ic_verified), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(14.dp))
                    }
                }
                // Previews are masked by design: content only shows inside the chat.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(R.drawable.ic_lock), null, tint = CipherColors.TextMuted, modifier = Modifier.size(12.dp))
                    Text(stringResource(R.string.chats_preview_masked), style = MonoType.medium, color = CipherColors.TextMuted)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    conversation.lastActivityAt?.let(::formatListTime).orEmpty(),
                    style = MonoType.medium,
                    color = if (conversation.unreadCount > 0) CipherColors.EmeraldBright else CipherColors.TextMuted,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (conversation.timerSeconds > 0) {
                        Icon(painterResource(R.drawable.ic_timer), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(12.dp))
                        Text(timerLabel(conversation.timerSeconds), style = MonoType.small, color = CipherColors.EmeraldBright)
                    }
                    if (conversation.unreadCount > 0) UnreadBadge(conversation.unreadCount)
                }
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    Box(
        Modifier.background(CipherColors.Emerald, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else count.toString(), style = MonoType.medium, color = CipherColors.Canvas)
    }
}

@Composable
private fun EncryptionFooter(isEmpty: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isEmpty) EmptyState(stringResource(R.string.chats_empty))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_verified), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(14.dp))
            Text(stringResource(R.string.e2ee_label), style = MonoType.medium, color = CipherColors.TextMuted)
        }
        Text(
            stringResource(R.string.chats_footer),
            style = MaterialTheme.typography.bodySmall,
            color = CipherColors.TextMuted,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
