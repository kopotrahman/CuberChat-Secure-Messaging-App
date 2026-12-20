package com.cuberchat.messenger.data.push

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Finds messages waiting on the server, shows the masked "New message"
 * notification and writes "delivered" receipts, all without decrypting.
 *
 * Runs on every data-only push and, as a fallback that needs no server at all,
 * every 15 minutes through WorkManager (Android's minimum period). Without the
 * push relay, that periodic check is how a backgrounded phone learns about mail.
 */
@Singleton
class InboxChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val vault: VaultManager,
    private val acknowledger: LockedDeliveryAcknowledger,
    private val notifier: MessageNotifier,
) {
    private val mutex = Mutex()
    private val prefs by lazy { context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE) }

    fun schedulePeriodicCheck() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<InboxCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    /**
     * @param pushed true when a push announced new mail: notify even if the
     * waiting messages cannot be listed (e.g. offline).
     * @param appInForeground whether the UI is visible (the process lifecycle is at least STARTED).
     */
    suspend fun check(pushed: Boolean, appInForeground: Boolean) = mutex.withLock {
        val uid = auth.currentUserIdOrNull() ?: return@withLock
        val session = vault.session.value
        if (session != null && !session.isDecoy) {
            // The real vault is open: the sync engine fetches messages live and
            // sends receipts. Only a backgrounded app still needs the notification.
            if (pushed && !appInForeground) notifier.showNewMessage()
            return@withLock
        }

        val pending = runCatching { acknowledger.pending(uid) }
            .onFailure { Timber.w("Inbox check failed: %s", it.javaClass.simpleName) }
            .getOrNull()

        val newMessages = if (pending == null) {
            emptyList()
        } else {
            val update = InboxFingerprints.update(remembered(), pending.map { it.id })
            remember(update.remembered)
            pending.filter { it.id in update.newIds }
        }

        // With the decoy open, a notification would hint that another vault exists.
        if (session == null && (newMessages.isNotEmpty() || (pushed && pending == null))) {
            notifier.showNewMessage()
        }
        acknowledger.acknowledge(uid, newMessages)
    }

    private fun remembered(): Set<String> = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty()

    private fun remember(fingerprints: Set<String>) = prefs.edit { putStringSet(KEY_SEEN, fingerprints) }

    /** Forgets everything (sign-out / erase). */
    fun clear() = prefs.edit { clear() }

    class InboxCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val checker = EntryPointAccessors.fromApplication(applicationContext, InboxEntryPoint::class.java).inboxChecker()
            val inForeground = withContext(Dispatchers.Main) {
                ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            if (!inForeground) checker.check(pushed = false, appInForeground = false)
            return Result.success()
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface InboxEntryPoint {
        fun inboxChecker(): InboxChecker
    }

    private companion object {
        const val WORK_NAME = "inbox-check"
        const val PREFS_FILE = "inbox_check"
        const val KEY_SEEN = "seen"
    }
}
