package com.cuberchat.messenger.data.decoy

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.vault.DecoySeeder
import com.cuberchat.messenger.vault.SettingKeys
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Which real conversations the duress PIN shows, and the copy that makes it so.
 *
 * The choice is stored only in the real vault. While that vault is open, the
 * chosen conversations are copied into the decoy database and kept up to date.
 * Choosing the first one removes the sample chats from the decoy.
 */
@OptIn(FlowPreview::class)
@Singleton
class DecoyChats @Inject constructor(
    private val vault: VaultManager,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var lastWritten: Pair<AppDatabase, DecoySnapshot>? = null

    fun start() {
        scope.launch {
            vault.session.collectLatest { session ->
                if (session == null || session.isDecoy) return@collectLatest
                val db = session.database
                db.invalidationTracker.createFlow("contacts", "conversations", "messages", "settings")
                    .debounce(DEBOUNCE_MS)
                    .catch { log(it) }
                    .collect { runLogged { update(db) } }
            }
        }
    }

    /** Peers whose conversation the duress PIN shows. */
    fun observeShown(): Flow<Set<String>> = vault.databaseFlow(emptySet()) { db ->
        db.settingsDao().observe(SettingKeys.DECOY_SHOWN).map(::parse)
    }

    /** Takes effect in the decoy before returning, even if the caller goes away. */
    suspend fun setShown(peerId: String, shown: Boolean) = withContext(NonCancellable) {
        val session = vault.session.value?.takeUnless { it.isDecoy } ?: throw DomainError.VaultLocked()
        mutex.withLock {
            val current = session.database.peers(SettingKeys.DECOY_SHOWN)
            session.database.setPeers(SettingKeys.DECOY_SHOWN, if (shown) current + peerId else current - peerId)
        }
        update(session.database)
    }

    private suspend fun update(real: AppDatabase) = mutex.withLock {
        val shown = real.peers(SettingKeys.DECOY_SHOWN)
        val copied = real.peers(SettingKeys.DECOY_COPIED)
        if (shown.isEmpty() && copied.isEmpty()) return@withLock
        val now = clock.now()
        val snapshot = DecoyCopier.read(real, shown, now)
        if (shown == copied && lastWritten == real to snapshot) return@withLock

        // Recorded first, so an interrupted copy is still cleaned up later.
        real.setPeers(SettingKeys.DECOY_COPIED, copied + shown)
        val written = vault.withDecoyDatabase { decoy ->
            val samples = decoy.copyDao().peersWithEmails(DecoySeeder.SAMPLE_EMAILS)
            DecoyCopier.write(real, decoy, snapshot, remove = copied + samples - shown, now = now)
        }
        if (written) {
            real.setPeers(SettingKeys.DECOY_COPIED, shown)
            lastWritten = real to snapshot
        }
    }

    private suspend fun AppDatabase.peers(key: String): Set<String> = parse(settingsDao().get(key))

    private suspend fun AppDatabase.setPeers(key: String, peers: Set<String>) {
        if (peers(key) != peers) settingsDao().put(SettingEntity(key, peers.joinToString(",")))
    }

    private suspend fun runLogged(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log(e) // Usually the vault was locked meanwhile; the next unlock tries again.
        }
    }

    // Neutral wording: a log must not reveal that a second space exists.
    private fun log(error: Throwable) = Timber.w("Local copy failed: %s", error.javaClass.simpleName)

    private companion object {
        const val DEBOUNCE_MS = 500L

        fun parse(value: String?): Set<String> = value.orEmpty().split(',').filterTo(LinkedHashSet()) { it.isNotEmpty() }
    }
}
