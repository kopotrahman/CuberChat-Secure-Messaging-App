package com.cuberchat.messenger.data.settings

import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.data.local.requireDatabase
import com.cuberchat.messenger.vault.SettingKeys
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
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

    /** On by default. While locked, or if the vault closes mid-read: off. */
    fun observeShareActiveStatus(): Flow<Boolean> = vault.databaseFlow(false) { db ->
        db.settingsDao().observe(SettingKeys.SHARE_ACTIVE_STATUS).map { it != OFF }.catch { }
    }

    suspend fun setShareActiveStatus(share: Boolean) {
        vault.requireDatabase().settingsDao().put(SettingEntity(SettingKeys.SHARE_ACTIVE_STATUS, if (share) ON else OFF))
    }

    private companion object {
        const val ON = "1"
        const val OFF = "0"
    }

    private fun String?.toSeconds(): Long = this?.toLongOrNull() ?: SettingKeys.DEFAULT_AUTO_LOCK_SECONDS
}
