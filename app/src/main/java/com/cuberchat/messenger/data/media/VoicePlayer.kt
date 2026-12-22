package com.cuberchat.messenger.data.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class VoicePlayback(val messageId: String, val playing: Boolean)

/** Plays one voice note at a time from memory. Other apps are not allowed to capture the sound. */
class VoicePlayer @Inject constructor(@ApplicationContext context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
        }
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
        .build()

    private var player: MediaPlayer? = null
    private val _playback = MutableStateFlow<VoicePlayback?>(null)
    val playback: StateFlow<VoicePlayback?> = _playback.asStateFlow()

    val positionMs: Long get() = runCatching { player?.currentPosition?.toLong() }.getOrNull() ?: 0

    /** @throws java.io.IOException if [audio] cannot be played. */
    suspend fun play(messageId: String, audio: ByteArray) {
        stop()
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(attributes)
            next.setDataSource(MemorySource(audio))
            withContext(Dispatchers.IO) { next.prepare() }
        } catch (e: Exception) {
            next.release()
            throw e
        }
        stop() // Another note may have started while this one was being prepared.
        next.setOnCompletionListener { stop() }
        player = next
        start(messageId)
    }

    fun pause() {
        val current = _playback.value ?: return
        runCatching { player?.pause() }
        audioManager.abandonAudioFocusRequest(focus)
        _playback.value = current.copy(playing = false)
    }

    fun resume() {
        _playback.value?.let { start(it.messageId) }
    }

    fun stop() {
        player?.release()
        player = null
        audioManager.abandonAudioFocusRequest(focus)
        _playback.value = null
    }

    private fun start(messageId: String) {
        audioManager.requestAudioFocus(focus)
        player?.start()
        _playback.value = VoicePlayback(messageId, playing = true)
    }

    private class MemorySource(private val bytes: ByteArray) : MediaDataSource() {
        override fun getSize(): Long = bytes.size.toLong()

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val count = minOf(size, bytes.size - position.toInt())
            bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }

        override fun close() = Unit
    }
}
