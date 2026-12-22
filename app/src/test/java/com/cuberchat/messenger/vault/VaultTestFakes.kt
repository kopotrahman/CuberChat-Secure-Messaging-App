package com.cuberchat.messenger.vault

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.SettingsDao
import com.cuberchat.messenger.data.local.VaultDatabaseFactory
import com.cuberchat.messenger.domain.Clock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk

/** Reversible stand-in for the Keystore cipher (the Keystore is unavailable on the JVM). */
class FakeMetaCipher : MetaCipher {
    override fun encrypt(plaintext: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    override fun decrypt(ciphertext: ByteArray) = encrypt(ciphertext)
    override fun destroy() = Unit
}

class FakeClock(var time: Long = 1_000_000L) : Clock {
    override fun now() = time
}

/** Records which file was opened with which key; returns mock databases that remember their settings per file. */
class RecordingDatabaseFactory : VaultDatabaseFactory {
    data class Opened(val fileName: String, val key: List<Byte>, val database: AppDatabase)

    val opened = mutableListOf<Opened>()
    val deleted = mutableListOf<String>()
    private val settings = mutableMapOf<String, MutableMap<String, String>>()

    override fun open(fileName: String, key: ByteArray): AppDatabase =
        mockk<AppDatabase>(relaxed = true) {
            val stored = settings.getOrPut(fileName) { mutableMapOf() }
            val dao = mockk<SettingsDao>()
            every { settingsDao() } returns dao
            coEvery { dao.get(any()) } answers { stored[firstArg<String>()] }
            coEvery { dao.put(any()) } answers { stored[firstArg<SettingEntity>().key] = firstArg<SettingEntity>().value }
        }.also { opened += Opened(fileName, key.toList(), it) }

    override fun delete(fileName: String) {
        deleted += fileName
    }
}
