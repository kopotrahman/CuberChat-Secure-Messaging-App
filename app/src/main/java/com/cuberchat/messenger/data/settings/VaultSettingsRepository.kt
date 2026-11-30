package com.cuberchat.messenger.data.settings

import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.data.local.requireDatabase
import com.cuberchat.messenger.vault.SettingKeys
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Settings stored inside the open vault, so the real and decoy vaults each keep their own. */
@Singleton
class VaultSettingsRepository @Inject constructor(private val vault: VaultManager) {

    fun observeAutoLockSeconds(): Flow<Long> = vault.databaseFlow(SettingKeys.DEFAULT_AUTO_LOCK_SECONDS) { db ->
        db.settingsDao().observe(SettingKeys.AUTO_LOCK_SECONDS).map { it.toSeconds() }
    }

    /** Falls back to the default when locked. */
    suspend fun autoLockSeconds(): Long =
        vault.session.value?.database?.settingsDao()?.get(SettingKeys.AUTO_LOCK_SECONDS).toSeconds()

    suspend fun setAutoLockSeconds(seconds: Long) {
        require(seconds in SettingKeys.AUTO_LOCK_OPTIONS) { "Unsupported auto-lock timeout" }
        vault.requireDatabase().settingsDao().put(SettingEntity(SettingKeys.AUTO_LOCK_SECONDS, seconds.toString()))
    }

    private fun String?.toSeconds(): Long = this?.toLongOrNull() ?: SettingKeys.DEFAULT_AUTO_LOCK_SECONDS
}
