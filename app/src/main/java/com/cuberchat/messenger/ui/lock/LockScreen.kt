package com.cuberchat.messenger.ui.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.PinDots
import com.cuberchat.messenger.ui.common.PinPad
import com.cuberchat.messenger.ui.common.StatusPill
import com.cuberchat.messenger.ui.common.authenticateWithBiometric
import com.cuberchat.messenger.ui.theme.CipherColors
import kotlinx.coroutines.launch

/**
 * The lock screen looks identical whatever PINs exist: it never mentions a
 * duress PIN, so seeing it reveals nothing.
 */
@Composable
fun LockScreen(viewModel: LockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.lock_biometric_title)
    val cancel = stringResource(R.string.lock_biometric_use_pin)

    val promptBiometric: () -> Unit = {
        val cipher = viewModel.biometricCipher()
        if (activity != null && cipher != null) {
            scope.launch {
                activity.authenticateWithBiometric(cipher, title, cancel)?.let(viewModel::onBiometricAuthenticated)
            }
        }
    }
    LaunchedEffect(Unit) { if (state.biometricEnabled) promptBiometric() }

    Surface(modifier = Modifier.fillMaxSize(), color = CipherColors.Canvas) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            LockHeader(title = stringResource(R.string.lock_title), subtitle = stringResource(R.string.lock_subtitle))
            StatusPill(text = stringResource(R.string.lock_vault_pill))
            PinDots(filled = state.entry.length, isError = state.wrongPin)
            Text(
                text = when {
                    state.lockoutSeconds > 0 -> stringResource(R.string.lock_try_again_in, state.lockoutSeconds)
                    state.wrongPin -> stringResource(R.string.lock_wrong_pin)
                    state.checking -> stringResource(R.string.lock_checking)
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.checking) CipherColors.TextMuted else MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(20.dp),
            )
            PinPad(
                enabled = !state.checking && state.lockoutSeconds == 0L,
                onDigit = viewModel::onDigit,
                onBackspace = viewModel::onBackspace,
                onBiometric = if (state.biometricEnabled) promptBiometric else null,
            )
        }
    }
}

/** Padlock badge, title and subtitle shared by the lock and setup screens. */
@Composable
fun LockHeader(title: String, subtitle: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = CircleShape, color = CipherColors.ContainerHigh, modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = CipherColors.EmeraldBright,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = CipherColors.TextPrimary, textAlign = TextAlign.Center)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = CipherColors.TextMuted, textAlign = TextAlign.Center)
        }
    }
}
