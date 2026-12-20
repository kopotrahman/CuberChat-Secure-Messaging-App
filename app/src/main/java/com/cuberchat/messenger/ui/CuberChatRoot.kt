package com.cuberchat.messenger.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.ui.auth.AuthScreen
import com.cuberchat.messenger.ui.call.CallOverlay
import com.cuberchat.messenger.ui.lock.LockScreen
import com.cuberchat.messenger.ui.navigation.MainNavHost
import com.cuberchat.messenger.ui.setup.PinSetupScreen
import com.cuberchat.messenger.ui.setup.PostUnlockEffects

/** Top-level switch: sign in -> PIN setup -> lock screen -> app (+ call screen on top). */
@Composable
fun CuberChatRoot(viewModel: SessionViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        RootState.SignedOut -> AuthScreen()
        RootState.NeedsPinSetup -> PinSetupScreen()
        RootState.Locked -> LockScreen()
        is RootState.Unlocked -> key(current.generation) {
            PostUnlockEffects()
            Box {
                MainNavHost()
                // Above everything else while a call exists.
                CallOverlay()
            }
        }
    }
}
