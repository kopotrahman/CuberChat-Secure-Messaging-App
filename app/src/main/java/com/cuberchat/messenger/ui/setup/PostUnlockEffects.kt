package com.cuberchat.messenger.ui.setup

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.authenticateWithBiometric
import com.cuberchat.messenger.vault.BiometricEnrollment
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PostUnlockViewModel @Inject constructor(
    val enrollment: BiometricEnrollment,
) : ViewModel()

/**
 * One-off prompts after unlocking, run in sequence so dialogs never overlap:
 * 1. Right after first-run setup, bind biometric unlock to the new real vault
 *    if the user kept the default (ON).
 * 2. Android 13+: ask for the notification permission (masked notifications).
 */
@Composable
fun PostUnlockEffects(viewModel: PostUnlockViewModel = hiltViewModel()) {
    val activity = LocalActivity.current as? FragmentActivity ?: return
    val title = stringResource(R.string.setup_biometric_prompt)
    val cancel = stringResource(R.string.cancel)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        val enrollment = viewModel.enrollment
        if (enrollment.offerAfterSetup) {
            enrollment.offerAfterSetup = false
            runCatching { enrollment.prepareCipher() }.getOrNull()?.let { cipher ->
                activity.authenticateWithBiometric(cipher, title, cancel)?.let { enrollment.enable(it) }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
