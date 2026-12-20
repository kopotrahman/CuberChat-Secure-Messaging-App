package com.cuberchat.messenger.data.call

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.cuberchat.messenger.data.push.CallNotifier
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import timber.log.Timber

/**
 * Keeps the microphone (and camera) usable while a call runs with the app in
 * the background or the vault locked. Its notification is masked like all
 * others: "Call in progress", no name.
 */
@AndroidEntryPoint
class CallForegroundService : Service() {

    @Inject lateinit var notifier: CallNotifier
    @Inject lateinit var calls: CallManager

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HANG_UP) {
            calls.hangUp()
            return START_NOT_STICKY
        }
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        try {
            ServiceCompat.startForeground(this, CallNotifier.ONGOING_ID, notifier.ongoing(), serviceType(video))
        } catch (e: RuntimeException) {
            // Missing permission or started from the background: the call still runs while visible.
            Timber.w("Call foreground service refused: %s", e.javaClass.simpleName)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun serviceType(video: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (video && granted(Manifest.permission.CAMERA)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        return type
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_HANG_UP = "com.cuberchat.messenger.action.HANG_UP"
        private const val EXTRA_VIDEO = "video"

        fun start(context: Context, video: Boolean) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, CallForegroundService::class.java).putExtra(EXTRA_VIDEO, video),
                )
            }.onFailure { Timber.w("Call service start failed: %s", it.javaClass.simpleName) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallForegroundService::class.java))
        }
    }
}
