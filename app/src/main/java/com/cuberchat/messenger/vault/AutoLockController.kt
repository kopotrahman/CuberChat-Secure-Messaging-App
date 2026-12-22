package com.cuberchat.messenger.vault

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.cuberchat.messenger.data.settings.VaultSettingsRepository
import com.cuberchat.messenger.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Locks the vault after the app has been in the background for the configured
 * time. A timer wipes keys from memory even if the user never returns; the
 * check in [onStart] covers the case where the process was frozen meanwhile.
 * Cold start is always locked because sessions only live in memory.
 */
@Singleton
class AutoLockController @Inject constructor(
    private val vault: VaultManager,
    private val settings: VaultSettingsRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) : DefaultLifecycleObserver {

    private var backgroundedAt: Long? = null
    private var timeoutMs: Long = SettingKeys.DEFAULT_AUTO_LOCK_SECONDS * 1000
    private var pendingLock: Job? = null
    private var returnExpected = false

    fun start() = ProcessLifecycleOwner.get().lifecycle.addObserver(this)

    /**
     * The user is about to pick a photo in Android's picker, which counts as
     * leaving the app. For that one absence, allow at least [PICKER_GRACE_MS];
     * otherwise "Immediately" would make it impossible to send a photo.
     */
    fun expectReturn() {
        returnExpected = true
    }

    override fun onStop(owner: LifecycleOwner) {
        if (vault.session.value == null) return
        backgroundedAt = SystemClock.elapsedRealtime()
        val grace = if (returnExpected) PICKER_GRACE_MS else 0
        returnExpected = false
        pendingLock = scope.launch {
            timeoutMs = max(settings.autoLockSeconds() * 1000, grace)
            delay(timeoutMs)
            vault.lock()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        pendingLock?.cancel()
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (SystemClock.elapsedRealtime() - since >= timeoutMs) vault.lock()
    }

    private companion object {
        const val PICKER_GRACE_MS = 60_000L
    }
}
