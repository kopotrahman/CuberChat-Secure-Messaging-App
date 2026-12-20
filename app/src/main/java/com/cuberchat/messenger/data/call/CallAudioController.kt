package com.cuberchat.messenger.data.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phone-call audio: communication mode, audio focus, earpiece/speaker routing,
 * and the proximity sensor that turns the screen off against the ear.
 */
@Singleton
class CallAudioController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    private var focusRequest: AudioFocusRequest? = null
    private var proximityLock: PowerManager.WakeLock? = null
    private var previousMode: Int? = null

    fun start(speakerOn: Boolean) {
        if (previousMode != null) return
        previousMode = audio.mode
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .build()
            .also(audio::requestAudioFocus)
        setSpeaker(speakerOn)
    }

    /** Speaker for video calls and hands-free; earpiece (with the proximity sensor) otherwise. */
    fun setSpeaker(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (on) {
                audio.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let(audio::setCommunicationDevice)
            } else {
                audio.clearCommunicationDevice()
            }
        } else {
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = on
        }
        setProximity(!on)
    }

    fun stop() {
        val mode = previousMode ?: return
        previousMode = null
        setProximity(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audio.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = false
        }
        focusRequest?.let(audio::abandonAudioFocusRequest)
        focusRequest = null
        audio.mode = mode
    }

    private fun setProximity(enabled: Boolean) {
        if (enabled) {
            if (proximityLock?.isHeld == true) return
            if (!power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            proximityLock = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, WAKE_LOCK_TAG)
                .apply { acquire(MAX_CALL_MS) }
        } else {
            proximityLock?.takeIf { it.isHeld }?.release()
            proximityLock = null
        }
    }

    private companion object {
        const val WAKE_LOCK_TAG = "cuberchat:call-proximity"
        const val MAX_CALL_MS = 4L * 60 * 60 * 1000
    }
}
