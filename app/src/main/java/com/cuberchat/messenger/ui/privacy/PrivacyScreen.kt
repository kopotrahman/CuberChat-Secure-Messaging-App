package com.cuberchat.messenger.ui.privacy

import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.ui.chats.ScreenTitle
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.SectionLabel
import com.cuberchat.messenger.ui.common.StatusPill
import com.cuberchat.messenger.ui.common.authenticateWithBiometric
import com.cuberchat.messenger.ui.common.autoLockLabel
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.vault.SettingKeys
import kotlinx.coroutines.launch

@Composable
fun PrivacyScreen(
    onEditProfile: () -> Unit,
    onChangePin: () -> Unit,
    onChatVisibility: () -> Unit,
    viewModel: PrivacyViewModel = hiltViewModel(),
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val biometricEnabled by viewModel.biometricEnabled.collectAsStateWithLifecycle()
    val biometricFailed by viewModel.biometricFailed.collectAsStateWithLifecycle()
    val autoLock by viewModel.autoLockSeconds.collectAsStateWithLifecycle()
    val shareActiveStatus by viewModel.shareActiveStatus.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.refreshBiometric() }
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    var confirmErase by remember { mutableStateOf(false) }
    val promptTitle = stringResource(R.string.setup_biometric_prompt)
    val cancel = stringResource(R.string.cancel)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle(stringResource(R.string.privacy_title))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            profile?.let { ProfileCard(it, onEditProfile) }
            SectionLabel(stringResource(R.string.privacy_access_control))
            CipherCard(Modifier.fillMaxWidth()) {
                SettingRow(
                    icon = R.drawable.ic_fingerprint,
                    title = stringResource(R.string.privacy_biometric),
                    subtitle = stringResource(
                        when {
                            !viewModel.biometricAvailable -> R.string.privacy_biometric_unavailable
                            biometricFailed -> R.string.privacy_biometric_failed
                            else -> R.string.privacy_biometric_body
                        },
                    ),
                ) {
                    CipherSwitch(
                        checked = biometricEnabled,
                        enabled = viewModel.biometricAvailable,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                viewModel.disableBiometric()
                            } else {
                                val cipher = viewModel.prepareBiometricCipher()
                                if (activity != null && cipher != null) {
                                    scope.launch {
                                        activity.authenticateWithBiometric(cipher, promptTitle, cancel)
                                            ?.let(viewModel::onBiometricAuthenticated)
                                    }
                                }
                            }
                        },
                    )
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(
                    icon = R.drawable.ic_key,
                    title = stringResource(R.string.privacy_change_pin),
                    subtitle = stringResource(R.string.privacy_change_pin_body),
                    onClick = onChangePin,
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), null, tint = CipherColors.TextMuted)
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(
                    icon = R.drawable.ic_visibility,
                    title = stringResource(R.string.visibility_title),
                    subtitle = stringResource(R.string.visibility_row_body),
                    onClick = onChatVisibility,
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), null, tint = CipherColors.TextMuted)
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(
                    icon = R.drawable.ic_timer,
                    title = stringResource(R.string.privacy_auto_lock),
                    subtitle = stringResource(R.string.privacy_auto_lock_body),
                ) {
                    AutoLockPicker(autoLock, viewModel::setAutoLock)
                }
            }

            SectionLabel(stringResource(R.string.privacy_anti_snooping))
            CipherCard(Modifier.fillMaxWidth()) {
                SettingRow(R.drawable.ic_schedule, stringResource(R.string.privacy_active_status), stringResource(R.string.privacy_active_status_body)) {
                    CipherSwitch(shareActiveStatus, enabled = true, onCheckedChange = viewModel::setShareActiveStatus)
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(R.drawable.ic_shield, stringResource(R.string.privacy_screenshots), stringResource(R.string.privacy_screenshots_body)) {
                    StatusPill(stringResource(R.string.privacy_always_on))
                }
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(R.drawable.ic_lock, stringResource(R.string.privacy_notifications), stringResource(R.string.privacy_notifications_body)) {
                    StatusPill(stringResource(R.string.privacy_always_on))
                }
                if (AutostartSettings.isNeeded) {
                    HorizontalDivider(color = CipherColors.GhostStroke)
                    SettingRow(
                        icon = R.drawable.ic_error,
                        title = stringResource(R.string.privacy_autostart),
                        subtitle = stringResource(R.string.privacy_autostart_body),
                        onClick = { AutostartSettings.open(context) },
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = CipherColors.TextMuted)
                    }
                }
            }

            SectionLabel(stringResource(R.string.privacy_session))
            CipherCard(Modifier.fillMaxWidth()) {
                SettingRow(R.drawable.ic_lock, stringResource(R.string.privacy_lock_now), null, onClick = viewModel::lockNow) {}
                HorizontalDivider(color = CipherColors.GhostStroke)
                SettingRow(
                    R.drawable.ic_logout,
                    stringResource(R.string.privacy_erase),
                    stringResource(R.string.privacy_erase_body),
                    danger = true,
                    onClick = { confirmErase = true },
                ) {}
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text(stringResource(R.string.privacy_erase_confirm_title)) },
            text = { Text(stringResource(R.string.privacy_erase_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { confirmErase = false; viewModel.eraseAndSignOut() }) {
                    Text(stringResource(R.string.privacy_erase_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmErase = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The user's photo, name and about text; opens the profile editor. */
@Composable
private fun ProfileCard(profile: UserProfile, onClick: () -> Unit) {
    CipherCard(Modifier.fillMaxWidth()) {
        Surface(onClick = onClick, color = Color.Transparent) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Avatar(profile.displayName, verified = false, size = 60.dp, photo = profile.photo)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.displayName, style = MaterialTheme.typography.titleLarge, color = CipherColors.TextPrimary)
                    Text(
                        profile.about.ifEmpty { stringResource(R.string.profile_edit) },
                        style = MaterialTheme.typography.bodySmall,
                        color = CipherColors.TextMuted,
                    )
                }
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.profile_edit), tint = CipherColors.EmeraldBright)
            }
        }
    }
}

@Composable
internal fun SettingRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String?,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = if (danger) CipherColors.DangerContainer.copy(alpha = 0.4f) else CipherColors.ContainerHigh, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(icon), null, tint = if (danger) CipherColors.Danger else CipherColors.EmeraldBright, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = if (danger) CipherColors.Danger else CipherColors.TextPrimary)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CipherColors.TextMuted) }
            }
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
    if (onClick != null) Surface(onClick = onClick, color = Color.Transparent) { content() } else content()
}

@Composable
internal fun CipherSwitch(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(checkedTrackColor = CipherColors.Emerald, checkedThumbColor = CipherColors.Canvas),
    )
}

@Composable
private fun AutoLockPicker(current: Long?, onSelected: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text(current?.let { autoLockLabel(it) } ?: "") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SettingKeys.AUTO_LOCK_OPTIONS.forEach { option ->
                DropdownMenuItem(text = { Text(autoLockLabel(option)) }, onClick = { expanded = false; onSelected(option) })
            }
        }
    }
}
