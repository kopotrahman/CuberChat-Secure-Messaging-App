package com.cuberchat.messenger.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import java.security.SecureRandom
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves a vault database file is unreadable without its key. Runs on a device
 * because SQLCipher is a native library (`./gradlew connectedDebugAndroidTest`).
 */
@RunWith(AndroidJUnit4::class)
class VaultDatabaseEncryptionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory = SqlCipherDatabaseFactory(context)
    private val fileName = "encryption_test.db"
    private val secret = "the eagle lands at midnight"

    private fun randomKey() = ByteArray(32).also(SecureRandom()::nextBytes)

    @After
    fun cleanUp() = factory.delete(fileName)

    private suspend fun createWithSecret(key: ByteArray) {
        val db = factory.open(fileName, key.copyOf())
        db.messageDao().insert(
            MessageEntity("m1", "a_b", "a", true, MessageKind.TEXT, secret, 1L, MessageStatus.SENT, null, 0),
        )
        db.close()
    }

    @Test
    fun fileHasNoSqliteHeaderAndNoPlaintext() = runTest {
        createWithSecret(randomKey())
        val bytes = context.getDatabasePath(fileName).readBytes()
        assertFalse(String(bytes, 0, 16, Charsets.ISO_8859_1).startsWith("SQLite format 3"))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains(secret))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("messages"))
    }

    @Test
    fun plainSqliteCannotOpenTheFile() = runTest {
        createWithSecret(randomKey())
        try {
            SQLiteDatabase.openDatabase(context.getDatabasePath(fileName).path, null, SQLiteDatabase.OPEN_READONLY).use {
                it.rawQuery("SELECT count(*) FROM sqlite_master", null).use { cursor -> cursor.moveToFirst() }
            }
            fail("Stock SQLite read an encrypted vault")
        } catch (expected: Exception) {
            // "file is not a database"
        }
    }

    @Test
    fun wrongKeyCannotOpenTheFile() = runTest {
        createWithSecret(randomKey())
        try {
            factory.open(fileName, randomKey()).close()
            fail("A wrong key opened the vault")
        } catch (expected: Exception) {
            // SQLCipher rejects the key on first read.
        }
    }

    @Test
    fun rightKeyReadsTheData() = runTest {
        val key = randomKey()
        createWithSecret(key)
        val db = factory.open(fileName, key.copyOf())
        assertEquals(secret, db.messageDao().get("m1", 0)!!.text)
        db.close()
    }
}
