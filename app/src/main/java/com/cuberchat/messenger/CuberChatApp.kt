package com.cuberchat.messenger

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import com.cuberchat.messenger.data.call.IncomingCallWatcher
import com.cuberchat.messenger.data.decoy.DecoyChats
import com.cuberchat.messenger.data.expiry.ExpiryPurger
import com.cuberchat.messenger.data.presence.PresenceTracker
import com.cuberchat.messenger.data.push.InboxChecker
import com.cuberchat.messenger.data.sync.SyncEngine
import com.cuberchat.messenger.vault.AutoLockController
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import timber.log.Timber

@HiltAndroidApp
class CuberChatApp : Application() {

    @Inject lateinit var autoLock: AutoLockController
    @Inject lateinit var syncEngine: SyncEngine
    @Inject lateinit var expiryPurger: ExpiryPurger
    @Inject lateinit var inboxChecker: InboxChecker
    @Inject lateinit var incomingCalls: IncomingCallWatcher
    @Inject lateinit var decoyChats: DecoyChats
    @Inject lateinit var presence: PresenceTracker

    override fun onCreate() {
        super.onCreate()
        // Release builds plant no tree, so every Timber call is a no-op.
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        blockAudioCapture()
        autoLock.start()
        syncEngine.start()
        expiryPurger.start()
        inboxChecker.schedulePeriodicCheck()
        incomingCalls.start()
        decoyChats.start()
        presence.start()
    }

    /**
     * FLAG_SECURE hides the picture from screen recorders; this keeps the sound
     * out, including from the phone's built-in recorder. Below Android 10 apps
     * cannot capture each other's sound at all.
     */
    private fun blockAudioCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(AudioManager::class.java).setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
        }
    }
}
