package com.cuberchat.messenger.data.call

import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.call.CallPolicy
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Listens for calls addressed to this user while the REAL vault is open, and
 * hands fresh ones to [CallManager]. Mirrors [com.cuberchat.messenger.data.sync.SyncEngine]:
 * nothing is read while locked or in the decoy, so the decoy never rings for
 * real contacts. While locked, the relay's push shows a masked "Incoming call"
 * notification; after unlocking, this watcher picks the call up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class IncomingCallWatcher @Inject constructor(
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val signaling: FirestoreCallSignaling,
    private val users: UserRepository,
    private val calls: CallManager,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(vault.session, auth.currentUserId) { session, uid ->
                if (session != null && !session.isDecoy && uid != null) session.database to uid else null
            }
                .distinctUntilChanged()
                .collectLatest { target -> target?.let { (db, uid) -> watch(db, uid) } }
        }
    }

    private suspend fun watch(db: AppDatabase, uid: String) {
        signaling.incoming(uid)
            .retryWhen { cause, attempt ->
                Timber.w("Incoming call listener failed: %s", cause.javaClass.simpleName)
                delay(min(MAX_BACKOFF_MS, 1_000L shl attempt.toInt().coerceAtMost(5)))
                true
            }
            .collect { records ->
                val now = clock.now()
                records
                    .filter { it.callerId != uid && CallPolicy.isFreshIncoming(it.createdAt, now) }
                    .forEach { record -> calls.onIncoming(record, nameOf(db, record.callerId)) }
            }
    }

    private suspend fun nameOf(db: AppDatabase, uid: String): String =
        runCatching { db.contactDao().get(uid)?.displayName }.getOrNull()
            ?: runCatching { users.getProfile(uid)?.displayName }.getOrNull()
            ?: PublicKeyDirectory.UNKNOWN_NAME

    private companion object {
        const val MAX_BACKOFF_MS = 30_000L
    }
}
