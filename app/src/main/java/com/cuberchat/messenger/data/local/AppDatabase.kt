package com.cuberchat.messenger.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/** One instance per vault file. Always opened through [VaultDatabaseFactory] with a SQLCipher key. */
@Database(
    entities = [
        ContactEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        AttachmentEntity::class,
        SettingEntity::class,
    ],
    version = 3,
    // 2: contacts gained about and photo. 3: attachments table.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun settingsDao(): SettingsDao
    abstract fun copyDao(): CopyDao
}
