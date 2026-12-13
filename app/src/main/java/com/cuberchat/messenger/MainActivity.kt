package com.cuberchat.messenger

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.cuberchat.messenger.ui.CuberChatRoot
import com.cuberchat.messenger.ui.theme.CuberChatTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * The app's single activity. A [FragmentActivity] because BiometricPrompt needs one.
 *
 * FLAG_SECURE is set before any content exists, on every launch path: it blocks
 * screenshots, screen recording, casting to insecure displays and the recents
 * thumbnail. It is intentionally not user-configurable.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CuberChatTheme {
                CuberChatRoot()
            }
        }
    }
}
