package com.cuberchat.messenger.data.call

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory

/**
 * Process-wide WebRTC state: the one-time native initialization and the EGL
 * context shared by the video encoder, decoder and on-screen renderers.
 */
@Singleton
class WebRtcEnvironment @Inject constructor(
    @param:ApplicationContext val context: Context,
) {
    private val initialized = AtomicBoolean(false)

    /** Created on first use and kept for the process lifetime (renderers may outlive a call briefly). */
    val eglBase: EglBase by lazy { EglBase.create() }

    fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions(),
            )
        }
    }
}
