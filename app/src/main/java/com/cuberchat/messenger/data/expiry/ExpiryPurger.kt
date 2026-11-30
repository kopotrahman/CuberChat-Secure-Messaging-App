package com.cuberchat.messenger.data.expiry

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Deletes expired messages from the open vault: immediately on unlock, every
 * [PURGE_INTERVAL_MS] while unlocked, and periodically via WorkManager.
 *
 * A locked vault cannot be purged (its key is not in memory); queries already
 * hide expired rows, and they are deleted on the next unlock.
 */
@Singleton
class ExpiryPurger @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val vault: VaultManager,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            vault.session.collectLatest { session ->
                while (session != null) {
                    purgeNow()
                    delay(PURGE_INTERVAL_MS)
                }
            }
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PurgeWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    suspend fun purgeNow(): Int {
        val database = vault.session.value?.database ?: return 0
        return runCatching { database.messageDao().deleteExpired(clock.now()) }
            .onFailure { Timber.w("Purge failed: %s", it.javaClass.simpleName) }
            .getOrDefault(0)
    }

    class PurgeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            EntryPointAccessors.fromApplication(applicationContext, PurgerEntryPoint::class.java).purger().purgeNow()
            return Result.success()
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface PurgerEntryPoint {
        fun purger(): ExpiryPurger
    }

    private companion object {
        const val WORK_NAME = "expiry-purge"
        const val PURGE_INTERVAL_MS = 15_000L
    }
}
