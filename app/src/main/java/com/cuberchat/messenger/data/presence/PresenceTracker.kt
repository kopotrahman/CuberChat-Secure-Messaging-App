package com.cuberchat.messenger.data.presence

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.cuberchat.messenger.data.local.ticker
import com.cuberchat.messenger.data.settings.VaultSettingsRepository
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.ActiveStatus
import com.cuberchat.messenger.domain.model.PresencePolicy
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Active status ("Online" / "Last seen"). Published only while the REAL vault is
 * open and the app is on screen; the decoy neither publishes nor reads it.
 * Hiding your own status also hides everyone else's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PresenceTracker @Inject constructor(
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val settings: VaultSettingsRepository,
    private val remote: FirestorePresence,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private enum class Mode { AWAY, ONLINE, HIDDEN }

    /** Null while locked or in the decoy; otherwise whether the user shares their status. */
    private val sharing: Flow<Boolean?> = vault.session
        .map { it != null && !it.isDecoy }
        .distinctUntilChanged()
        .flatMapLatest { real -> if (real) settings.observeShareActiveStatus() else flowOf(null) }
        .distinctUntilChanged()

    fun start() {
        val visible = ProcessLifecycleOwner.get().lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }
        scope.launch {
            combine(auth.currentUserId, sharing, visible) { uid, share, onScreen ->
                uid to when {
                    uid == null || share == null -> Mode.AWAY
                    !share -> Mode.HIDDEN
                    onScreen -> Mode.ONLINE
                    else -> Mode.AWAY
                }
            }
                .distinctUntilChanged()
                .collectLatest { (uid, mode) ->
                    when {
                        uid == null || mode == Mode.AWAY -> Unit
                        mode == Mode.HIDDEN -> quietly { remote.remove(uid) }
                        else -> stayOnline(uid)
                    }
                }
        }
    }

    private suspend fun stayOnline(uid: String) {
        try {
            while (true) {
                quietly { remote.publish(uid, online = true) }
                delay(PresencePolicy.HEARTBEAT_MS)
            }
        } finally {
            withContext(NonCancellable) { quietly { remote.publish(uid, online = false) } }
        }
    }

    /** The contact's status, or null if it is hidden, unknown, or this user hides their own. */
    fun observe(peerId: String): Flow<ActiveStatus?> = sharing.flatMapLatest { share ->
        if (share != true) return@flatMapLatest flowOf(null)
        val presence = remote.observe(peerId).retryWhen { _, _ ->
            // Not in the contact's list (yet): show nothing and look again later.
            emit(null)
            delay(RETRY_MS)
            true
        }
        combine(presence, clock.ticker(TICK_MS)) { current, now -> PresencePolicy.statusOf(current, now) }
    }.distinctUntilChanged()

    /** Firestore waits forever while offline, so every write is bounded; it still sends it later. */
    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            withTimeoutOrNull(WRITE_TIMEOUT_MS) { block() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w("Active status failed: %s", e.javaClass.simpleName)
        }
    }

    private companion object {
        const val WRITE_TIMEOUT_MS = 5_000L
        const val RETRY_MS = 60_000L
        const val TICK_MS = 15_000L
    }
}
