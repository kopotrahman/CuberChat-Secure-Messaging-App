package com.cuberchat.messenger.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.cuberchat.messenger.R

/** What the composer's attach and microphone buttons do, once Android has allowed it. */
class AttachmentActions(val pickPhoto: () -> Unit, val shareLocation: () -> Unit, val record: () -> Unit)

@Composable
fun rememberAttachmentActions(
    onPickerOpening: () -> Unit,
    onPhoto: (Uri) -> Unit,
    onLocation: () -> Unit,
    onRecord: () -> Unit,
): AttachmentActions {
    val context = LocalContext.current
    var confirmLocation by remember { mutableStateOf(false) }
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(onPhoto) }
    val locationPermission = rememberLauncherForActivityResult(RequestMultiplePermissions()) { results ->
        if (results.values.any { it }) onLocation() else Toast.makeText(context, R.string.chat_location_permission, Toast.LENGTH_LONG).show()
    }
    val microphonePermission = rememberLauncherForActivityResult(RequestMultiplePermissions()) { results ->
        if (results.values.none { it }) Toast.makeText(context, R.string.chat_voice_permission, Toast.LENGTH_LONG).show()
    }

    if (confirmLocation) {
        AlertDialog(
            onDismissRequest = { confirmLocation = false },
            title = { Text(stringResource(R.string.chat_location_confirm_title)) },
            text = { Text(stringResource(R.string.chat_location_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLocation = false
                        if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
                            onLocation()
                        } else {
                            locationPermission.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                            )
                        }
                    },
                ) { Text(stringResource(R.string.chat_send)) }
            },
            dismissButton = { TextButton(onClick = { confirmLocation = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    return AttachmentActions(
        pickPhoto = {
            onPickerOpening()
            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        },
        shareLocation = { confirmLocation = true },
        record = {
            if (granted(Manifest.permission.RECORD_AUDIO)) {
                onRecord()
            } else {
                microphonePermission.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
        },
    )
}
