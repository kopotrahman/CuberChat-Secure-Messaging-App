package com.cuberchat.messenger.ui.privacy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Xiaomi, Redmi and POCO phones block pushes to a closed app unless the user
 * turns on "Autostart". There is no API to request or read it, only to open its settings.
 */
object AutostartSettings {
    val isNeeded: Boolean get() = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

    fun open(context: Context) {
        val autostart = Intent().setComponent(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        )
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        // Not every MIUI / HyperOS version exposes the first screen.
        runCatching { context.startActivity(autostart) }.onFailure { runCatching { context.startActivity(appDetails) } }
    }
}
