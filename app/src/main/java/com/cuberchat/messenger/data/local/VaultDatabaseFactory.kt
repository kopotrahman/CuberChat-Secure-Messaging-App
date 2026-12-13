package com.cuberchat.messenger.data.local

import android.content.Context
import androidx.room.Room
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** Opens a vault database file with a raw 32-byte SQLCipher key. */
interface VaultDatabaseFactory {
    fun open(fileName: String, key: ByteArray): AppDatabase

    fun delete(fileName: String)
}

@Singleton
class SqlCipherDatabaseFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : VaultDatabaseFactory {

    override fun open(fileName: String, key: ByteArray): AppDatabase {
        loadNativeLibrary()
        val database = Room.databaseBuilder(context, AppDatabase::class.java, fileName)
            // SupportOpenHelperFactory zeroes the passphrase array after use.
            .openHelperFactory(SupportOpenHelperFactory(rawKeyPassphrase(key)))
            .build()
        // Open eagerly so a bad key fails here, not on the first query.
        database.openHelper.writableDatabase
        return database
    }

    override fun delete(fileName: String) {
        context.deleteDatabase(fileName)
    }

    private companion object {
        @Volatile private var loaded = false

        @Synchronized
        fun loadNativeLibrary() {
            if (!loaded) {
                System.loadLibrary("sqlcipher")
                loaded = true
            }
        }

        /**
         * `x'<64 hex>'` tells SQLCipher to use the bytes directly as the AES key,
         * skipping its own PBKDF2 (our key is already 256 bits of randomness).
         */
        fun rawKeyPassphrase(key: ByteArray): ByteArray {
            require(key.size == 32) { "SQLCipher key must be 32 bytes" }
            val hex = CharArray(64)
            key.forEachIndexed { i, b ->
                hex[i * 2] = HEX[(b.toInt() shr 4) and 0xF]
                hex[i * 2 + 1] = HEX[b.toInt() and 0xF]
            }
            val passphrase = ByteArray(67)
            passphrase[0] = 'x'.code.toByte()
            passphrase[1] = '\''.code.toByte()
            hex.forEachIndexed { i, c -> passphrase[i + 2] = c.code.toByte() }
            passphrase[66] = '\''.code.toByte()
            hex.fill('0')
            return passphrase
        }

        val HEX = "0123456789abcdef".toCharArray()
    }
}
