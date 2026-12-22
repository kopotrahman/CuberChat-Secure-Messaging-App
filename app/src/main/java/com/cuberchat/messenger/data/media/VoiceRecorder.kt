package com.cuberchat.messenger.data.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.cuberchat.messenger.domain.model.AttachmentLimits
import com.cuberchat.messenger.domain.model.Draft
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.FutureTask
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Records one voice note at a time. The audio goes through a pipe straight into
 * memory, so an unencrypted recording is never written to storage.
 */
class VoiceRecorder @Inject constructor(@param:ApplicationContext private val context: Context) {

    private class Recording(
        val recorder: MediaRecorder,
        val output: ParcelFileDescriptor,
        val audio: FutureTask<ByteArray>,
        val startedAt: Long,
    )

    private var recording: Recording? = null

    /** The microphone permission must already be granted. @return false if the microphone is unavailable. */
    fun start(): Boolean {
        cancel()
        val (input, output) = ParcelFileDescriptor.createPipe()
        val audio = FutureTask { ParcelFileDescriptor.AutoCloseInputStream(input).use { it.readBytes() } }
        thread(name = "voice-note") { audio.run() }
        val recorder = newRecorder()
        return try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            // Keeps other apps from listening to the microphone at the same time.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) recorder.setPrivacySensitive(true)
            // ADTS can be written to a pipe; MP4 needs a seekable file.
            recorder.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioChannels(1)
            recorder.setAudioSamplingRate(SAMPLE_RATE)
            recorder.setAudioEncodingBitRate(BIT_RATE)
            recorder.setOutputFile(output.fileDescriptor)
            recorder.prepare()
            recorder.start()
            recording = Recording(recorder, output, audio, SystemClock.elapsedRealtime())
            true
        } catch (e: Exception) {
            Timber.w("Recording failed to start: %s", e.javaClass.simpleName)
            recorder.release()
            output.close()
            false
        }
    }

    /** @return the voice note, or null if nothing usable was recorded. */
    suspend fun stop(): Draft.Voice? {
        val current = recording ?: return null
        recording = null
        return withContext(Dispatchers.IO) {
            val duration = SystemClock.elapsedRealtime() - current.startedAt
            val stopped = current.close()
            val audio = runCatching { current.audio.get() }.getOrNull()
            if (!stopped || audio == null || duration < AttachmentLimits.MIN_VOICE_MS || audio.size !in 1..AttachmentLimits.MAX_BYTES) {
                null
            } else {
                Draft.Voice(audio, duration.coerceAtMost(AttachmentLimits.MAX_VOICE_MS))
            }
        }
    }

    fun cancel() {
        recording?.close()
        recording = null
    }

    /** Stopping throws if no sound arrived yet. */
    private fun Recording.close(): Boolean {
        val stopped = runCatching { recorder.stop() }.isSuccess
        recorder.release()
        runCatching { output.close() }
        return stopped
    }

    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    private companion object {
        const val SAMPLE_RATE = 16_000

        /** Two minutes stay well below [AttachmentLimits.MAX_BYTES]. */
        const val BIT_RATE = 24_000
    }
}
