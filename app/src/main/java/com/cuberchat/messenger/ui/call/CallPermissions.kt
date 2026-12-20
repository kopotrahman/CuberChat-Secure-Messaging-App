package com.cuberchat.messenger.ui.call

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.cuberchat.messenger.R

/**
 * Asks for the microphone (and, for video, the camera) right before a call.
 * The microphone is required; without the camera a video call still runs,
 * receiving video but sending none.
 *
 * @return a function taking `video` and the action to run once allowed.
 */
@Composable
fun rememberCallPermissionRequest(): (video: Boolean, onGranted: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val action = pending
        pending = null
        if (results[Manifest.permission.RECORD_AUDIO] == true) {
            action?.invoke()
        } else {
            Toast.makeText(context, R.string.call_permission_needed, Toast.LENGTH_LONG).show()
        }
    }
    return remember(launcher) {
        { video, onGranted ->
            pending = onGranted
            val permissions = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (video) add(Manifest.permission.CAMERA)
            }
            launcher.launch(permissions.toTypedArray())
        }
    }
}
