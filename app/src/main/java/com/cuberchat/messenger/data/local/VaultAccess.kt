package com.cuberchat.messenger.data.local

import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.vault.VaultManager
import com.cuberchat.messenger.vault.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** The open vault, or [DomainError.VaultLocked]. */
fun VaultManager.requireSession(): VaultSession = session.value ?: throw DomainError.VaultLocked()

fun VaultManager.requireDatabase(): AppDatabase = requireSession().database

/** Re-subscribes [query] whenever the vault opens, closes, or switches; emits [whenLocked] while locked. */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> VaultManager.databaseFlow(whenLocked: T, query: (AppDatabase) -> Flow<T>): Flow<T> =
    session.flatMapLatest { session -> session?.let { query(it.database) } ?: flowOf(whenLocked) }

/**
 * Emits the current time every [periodMs]. Queries that filter on expiry are
 * re-run on each tick, so a message disappears from the UI the moment it expires.
 */
fun Clock.ticker(periodMs: Long): Flow<Long> = flow {
    while (true) {
        emit(now())
        delay(periodMs)
    }
}
