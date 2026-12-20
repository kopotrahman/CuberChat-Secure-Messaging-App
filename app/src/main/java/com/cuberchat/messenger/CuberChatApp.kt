package com.cuberchat.messenger

import android.app.Application
import com.cuberchat.messenger.data.call.IncomingCallWatcher
import com.cuberchat.messenger.data.expiry.ExpiryPurger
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

    override fun onCreate() {
        super.onCreate()
        // Release builds plant no tree, so every Timber call is a no-op.
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        autoLock.start()
        syncEngine.start()
        expiryPurger.start()
        inboxChecker.schedulePeriodicCheck()
        incomingCalls.start()
    }
}
