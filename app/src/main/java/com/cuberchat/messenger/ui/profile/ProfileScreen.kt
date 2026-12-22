package com.cuberchat.messenger.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.theme.CipherColors

/** The user's own profile: tap the photo, name or about text to change it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val edit by viewModel.edit.collectAsStateWithLifecycle()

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
                title = { Text(stringResource(R.string.profile_title), color = CipherColors.TextPrimary) },
            )
        },
    ) { padding ->
        val current = profile ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            EditablePhoto(
                name = current.displayName,
                photo = current.photo,
                isSaving = edit.isSaving && edit.editing == null,
                viewModel = viewModel,
            )
            edit.error?.takeIf { edit.editing == null }?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error)
            }
            CipherCard(Modifier.fillMaxWidth()) {
                ProfileRow(R.drawable.ic_person, stringResource(R.string.profile_name), current.displayName) {
                    viewModel.startEditing(ProfileField.Name, current.displayName)
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                ProfileRow(
                    R.drawable.ic_chat,
                    stringResource(R.string.profile_about),
                    current.about.ifEmpty { stringResource(R.string.profile_about_empty) },
                ) { viewModel.startEditing(ProfileField.About, current.about) }
                HorizontalDivider(color = CipherColors.GhostStroke)
                ProfileRow(R.drawable.ic_lock, stringResource(R.string.auth_email), current.email, onClick = null)
            }
            Text(
                stringResource(R.string.profile_visibility),
                style = MaterialTheme.typography.bodySmall,
                color = CipherColors.TextMuted,
            )
        }
    }

    edit.editing?.let { EditDialog(it, edit, viewModel) }
}

@Composable
private fun EditablePhoto(name: String, photo: String?, isSaving: Boolean, viewModel: ProfileViewModel) {
    var menuOpen by remember { mutableStateOf(false) }
    // The system photo picker shares only the chosen picture: no storage permission needed.
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(viewModel::setPhoto) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    Box(contentAlignment = Alignment.Center) {
        Surface(
            onClick = { if (photo == null) pick() else menuOpen = true },
            enabled = !isSaving,
            shape = CircleShape,
            color = Color.Transparent,
        ) { Avatar(name, verified = false, size = 128.dp, photo = photo) }
        if (isSaving) CircularProgressIndicator(color = CipherColors.EmeraldBright)
        Surface(shape = CircleShape, color = CipherColors.EmeraldBright, modifier = Modifier.align(Alignment.BottomEnd).size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_edit),
                    stringResource(R.string.profile_change_photo),
                    tint = CipherColors.Canvas,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_change_photo)) },
                onClick = { menuOpen = false; pick() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_remove_photo), color = CipherColors.Danger) },
                onClick = { menuOpen = false; viewModel.removePhoto() },
            )
        }
    }
}

@Composable
private fun ProfileRow(@DrawableRes icon: Int, label: String, value: String, onClick: (() -> Unit)?) {
    Surface(onClick = onClick ?: {}, enabled = onClick != null, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(icon), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = CipherColors.TextMuted)
                Text(value, style = MaterialTheme.typography.titleMedium, color = CipherColors.TextPrimary)
            }
            if (onClick != null) {
                Icon(painterResource(R.drawable.ic_edit), null, tint = CipherColors.TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun EditDialog(field: ProfileField, state: ProfileEditState, viewModel: ProfileViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::cancelEditing,
        title = { Text(stringResource(if (field == ProfileField.Name) R.string.profile_edit_name else R.string.profile_edit_about)) },
        text = {
            OutlinedTextField(
                value = state.draft,
                onValueChange = viewModel::onDraftChange,
                enabled = !state.isSaving,
                singleLine = field == ProfileField.Name,
                isError = state.error != null,
                supportingText = {
                    Text(state.error?.let { stringResource(it) } ?: "${state.draft.length}/${field.maxLength}")
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = viewModel::saveDraft, enabled = !state.isSaving) {
                Text(stringResource(if (state.isSaving) R.string.profile_saving else R.string.profile_save))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::cancelEditing, enabled = !state.isSaving) { Text(stringResource(R.string.cancel)) }
        },
    )
}
