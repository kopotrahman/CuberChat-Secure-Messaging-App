package com.cuberchat.messenger.ui.contacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.ui.chats.ScreenTitle
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.StatusPill
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

@Composable
fun ContactsScreen(
    onOpenChat: (String) -> Unit,
    viewModel: ContactsViewModel = hiltViewModel(),
) {
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val addContact by viewModel.addContact.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        Column {
            ScreenTitle(stringResource(R.string.contacts_title))
            when (val list = contacts) {
                null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CipherColors.EmeraldBright)
                }
                else -> if (list.isEmpty()) {
                    EmptyState(stringResource(R.string.contacts_empty))
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(list, key = { it.uid }) { ContactRow(it, onClick = { onOpenChat(it.uid) }) }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = viewModel::openAddContact,
            icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            text = { Text(stringResource(R.string.contacts_add)) },
            containerColor = CipherColors.EmeraldBright,
            contentColor = CipherColors.Canvas,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (addContact.isOpen) {
        AddContactDialog(
            state = addContact,
            onEmailChange = viewModel::onAddContactEmailChange,
            onConfirm = viewModel::submitAddContact,
            onDismiss = viewModel::dismissAddContact,
        )
    }
}

@Composable
private fun ContactRow(contact: Contact, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = CipherColors.ContainerLow,
        border = BorderStroke(1.dp, CipherColors.GhostStroke),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(contact.displayName, contact.verified, photo = contact.photo)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(contact.displayName, style = MaterialTheme.typography.titleMedium, color = CipherColors.TextPrimary)
                Text(contact.email, style = MonoType.medium, color = CipherColors.TextMuted)
                if (contact.about.isNotEmpty()) {
                    Text(
                        contact.about,
                        style = MaterialTheme.typography.bodySmall,
                        color = CipherColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                contact.verified -> StatusPill(stringResource(R.string.contact_verified), R.drawable.ic_verified)
                !contact.hasKey -> StatusPill(stringResource(R.string.contact_no_key), color = CipherColors.TextMuted)
            }
        }
    }
}
