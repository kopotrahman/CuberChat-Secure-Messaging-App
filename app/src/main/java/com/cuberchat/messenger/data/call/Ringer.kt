package com.cuberchat.messenger.data.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-app sounds: the ringtone (incoming call, app open) and the ringback tone
 * the caller hears while waiting. Respects silent and vibrate modes.
 */
@Singleton
class Ringer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    private var ringtone: Ringtone? = null
    private var ringback: ToneGenerator? = null

    fun startRinging() {
        stop()
        val mode = audio.ringerMode
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            ringtone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
        if (mode != AudioManager.RINGER_MODE_SILENT) {
            vibrator?.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, 0))
        }
    }

    fun startRingback() {
        stop()
        ringback = runCatching {
            ToneGenerator(AudioManager.STREAM_VOICE_CALL, RINGBACK_VOLUME).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) }
        }.getOrNull()
    }

    fun stop() {
        ringtone?.stop()
        ringtone = null
        ringback?.run {
            stopTone()
            release()
        }
        ringback = null
        vibrator?.cancel()
    }

    private companion object {
        val VIBRATION_PATTERN = longArrayOf(0, 800, 800)
        const val RINGBACK_VOLUME = 60
    }
}
