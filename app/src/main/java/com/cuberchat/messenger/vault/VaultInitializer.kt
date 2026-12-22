package com.cuberchat.messenger.vault

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import javax.inject.Inject

/** Prepares a freshly created vault database. */
fun interface VaultInitializer {
    suspend fun initialise(database: AppDatabase, seedDecoyContent: Boolean)
}

class DefaultVaultInitializer @Inject constructor(
    private val decoySeeder: DecoySeeder,
) : VaultInitializer {
    override suspend fun initialise(database: AppDatabase, seedDecoyContent: Boolean) {
        database.settingsDao().put(
            SettingEntity(SettingKeys.AUTO_LOCK_SECONDS, SettingKeys.DEFAULT_AUTO_LOCK_SECONDS.toString()),
        )
        if (seedDecoyContent) decoySeeder.seed(database)
    }
}

/** Keys of the per-vault settings table. */
object SettingKeys {
    const val AUTO_LOCK_SECONDS = "auto_lock_seconds"
    const val PROFILE_NAME = "profile_name"
    const val PROFILE_ABOUT = "profile_about"
    const val PROFILE_PHOTO = "profile_photo"
    const val DEFAULT_AUTO_LOCK_SECONDS = 30L
    val AUTO_LOCK_OPTIONS = listOf(0L, 30L, 60L, 5 * 60L, 15 * 60L)
}
