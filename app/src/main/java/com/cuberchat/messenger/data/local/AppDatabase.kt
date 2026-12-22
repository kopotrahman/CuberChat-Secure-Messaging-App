package com.cuberchat.messenger.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/** One instance per vault file. Always opened through [VaultDatabaseFactory] with a SQLCipher key. */
@Database(
    entities = [ContactEntity::class, ConversationEntity::class, MessageEntity::class, SettingEntity::class],
    version = 2,
    // 2: contacts gained about and photo.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun settingsDao(): SettingsDao
}
