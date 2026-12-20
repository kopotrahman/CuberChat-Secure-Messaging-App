package com.cuberchat.messenger.data.push

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cuberchat.messenger.MainActivity
import com.cuberchat.messenger.R
import com.cuberchat.messenger.data.call.CallForegroundService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Call notifications. Like message notifications they never name the caller:
 * the push carries no identity, and the caller is only known after the real
 * vault is unlocked and the encrypted offer is decrypted.
 */
@Singleton
class CallNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /**
     * "Incoming call": rings until answered, dismissed or [RING_TIMEOUT_MS].
     * Full-screen on a locked or idle phone; tapping it opens the app's lock screen.
     */
    fun showIncoming() {
        if (!canNotify()) return
        ensureChannels()
        val title = context.getString(R.string.notification_incoming_call)
        val open = openAppIntent()
        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.notification_unlock_to_answer))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_INCOMING)
                    .setSmallIcon(R.drawable.ic_call)
                    .setContentTitle(title)
                    .build(),
            )
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setAutoCancel(true)
            .setOngoing(true)
            .setTimeoutAfter(RING_TIMEOUT_MS)
            .build()
            // Keep ringing (channel sound) until the notification goes away.
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        NotificationManagerCompat.from(context).notify(INCOMING_ID, notification)
    }

    fun cancelIncoming() = NotificationManagerCompat.from(context).cancel(INCOMING_ID)

    /** The foreground-service notification while a call is in progress. */
    fun ongoing(): Notification {
        ensureChannels()
        val hangUp = PendingIntent.getService(
            context,
            1,
            Intent(context, CallForegroundService::class.java).setAction(CallForegroundService.ACTION_HANG_UP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(context.getString(R.string.notification_call_in_progress))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(R.drawable.ic_call_end, context.getString(R.string.call_hang_up), hangUp)
            .build()
    }

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_INCOMING) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_INCOMING, context.getString(R.string.notification_channel_calls), NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
                    enableVibration(true)
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                },
            )
        }
        if (manager.getNotificationChannel(CHANNEL_ONGOING) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ONGOING, context.getString(R.string.notification_channel_ongoing_call), NotificationManager.IMPORTANCE_LOW)
                    .apply { lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE },
            )
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        2,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val ONGOING_ID = 3
        private const val INCOMING_ID = 2
        private const val CHANNEL_INCOMING = "calls"
        private const val CHANNEL_ONGOING = "ongoing_call"
        private const val RING_TIMEOUT_MS = 60_000L
    }
}
