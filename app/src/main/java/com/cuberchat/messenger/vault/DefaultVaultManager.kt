package com.cuberchat.messenger.vault

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.VaultDatabaseFactory
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Two-slot vault (see CLAUDE.md "Security rules").
 *
 * - `vault_a.db` / `vault_b.db`: SQLCipher databases with independent random keys.
 * - Metadata: two [VaultSlot]s in random order, the whole file encrypted by a Keystore key.
 * - Unlock always runs the KDF against both slots so timing does not reveal which matched.
 */
class DefaultVaultManager(
    private val slotCrypto: SlotCrypto,
    private val metadataFile: EncryptedFile,
    private val guard: AttemptGuard,
    private val databases: VaultDatabaseFactory,
    private val initializer: VaultInitializer,
    private val dispatcher: CoroutineDispatcher,
    private val random: SecureRandom = SecureRandom(),
) : VaultManager {

    private val mutex = Mutex()
    private val _session = MutableStateFlow<VaultSession?>(null)
    override val session: StateFlow<VaultSession?> = _session.asStateFlow()

    private val _isSetUp = MutableStateFlow(metadataFile.exists())
    override val isSetUp: StateFlow<Boolean> = _isSetUp.asStateFlow()

    override suspend fun setUp(realPin: String, duressPin: String?) = withContext(dispatcher) {
        mutex.withLock {
            check(!metadataFile.exists()) { "Vault already set up" }
            require(duressPin != realPin) { "Duress PIN must differ from the real PIN" }

            val realIndex = random.nextInt(2)
            val real = SlotPayload(isDecoy = false, fileIndex = realIndex, dbKey = slotCrypto.randomBytes(32))
            val decoy = SlotPayload(isDecoy = true, fileIndex = 1 - realIndex, dbKey = slotCrypto.randomBytes(32))
            val realSlot = slotCrypto.sealWithPin(realPin, real)
            val decoySlot = duressPin?.let { slotCrypto.sealWithPin(it, decoy) } ?: slotCrypto.sealWithRandomKek(decoy)
            val slots = if (random.nextBoolean()) listOf(realSlot, decoySlot) else listOf(decoySlot, realSlot)

            FILE_NAMES.forEach(databases::delete)
            // The decoy is always created and seeded so both files exist and look alike.
            databases.open(FILE_NAMES[decoy.fileIndex], decoy.dbKey.copyOf()).also { db ->
                initializer.initialise(db, seedDecoyContent = true)
                db.close()
            }
            decoy.wipe()

            val realDb = databases.open(FILE_NAMES[real.fileIndex], real.dbKey.copyOf())
            initializer.initialise(realDb, seedDecoyContent = false)
            metadataFile.write(VaultMetadata(slots).encode())
            guard.recordSuccess()
            _isSetUp.value = true
            _session.value = VaultSession(realDb, isDecoy = false, fileIndex = real.fileIndex, payload = real.encode())
            real.wipe()
        }
    }

    override suspend fun unlock(pin: String): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            guard.remainingLockoutMs().takeIf { it > 0 }?.let { return@withLock UnlockResult.LockedOut(it) }
            val metadata = readMetadata()
            // Evaluate both slots unconditionally: equal work whichever one matches.
            val opened = metadata.slots.map { slotCrypto.open(pin, it) }
            val match = opened.firstOrNull { it != null }
            opened.filterNotNull().filter { it !== match }.forEach(SlotPayload::wipe)
            if (match == null) {
                return@withLock UnlockResult.WrongPin(guard.recordFailure())
            }
            guard.recordSuccess()
            openSession(match)
            UnlockResult.Success
        }
    }

    override suspend fun unlockWithPayload(encodedPayload: ByteArray): Boolean = withContext(dispatcher) {
        mutex.withLock {
            val payload = runCatching { SlotPayload.decode(encodedPayload) }.getOrNull() ?: return@withLock false
            encodedPayload.fill(0)
            guard.recordSuccess()
            openSession(payload)
            true
        }
    }

    override suspend fun changePin(currentPin: String, newPin: String): ChangePinResult = withContext(dispatcher) {
        mutex.withLock {
            val open = _session.value ?: return@withLock ChangePinResult.WrongCurrentPin
            // Both failure answers are a PIN oracle, so they share the lock screen's rate limit.
            if (guard.remainingLockoutMs() > 0) return@withLock ChangePinResult.LockedOut
            val metadata = readMetadata()
            val results = metadata.slots.map { slotCrypto.open(currentPin, it) }
            val index = results.indexOfFirst { it != null && it.fileIndex == open.fileIndex }
            try {
                when {
                    index < 0 -> ChangePinResult.WrongCurrentPin.also { guard.recordFailure() }
                    // The new PIN must not also open the other slot, or unlock would be ambiguous.
                    slotCrypto.open(newPin, metadata.slots[1 - index])?.also(SlotPayload::wipe) != null ->
                        ChangePinResult.PinUnavailable.also { guard.recordFailure() }
                    else -> {
                        val payload = results[index]!!
                        metadataFile.write(metadata.withSlot(index, slotCrypto.sealWithPin(newPin, payload)).encode())
                        guard.recordSuccess()
                        ChangePinResult.Success
                    }
                }
            } finally {
                results.filterNotNull().forEach(SlotPayload::wipe)
            }
        }
    }

    override suspend fun linkDecoy(duressPin: String): UnlockResult = withContext(dispatcher) {
        mutex.withLock {
            guard.remainingLockoutMs().takeIf { it > 0 }?.let { return@withLock UnlockResult.LockedOut(it) }
            val opened = readMetadata().slots.map { slotCrypto.open(duressPin, it) }
            try {
                val open = _session.value
                val decoy = opened.firstOrNull { it != null && it.isDecoy && open != null && it.fileIndex != open.fileIndex }
                if (decoy == null || open == null) return@withLock UnlockResult.WrongPin(guard.recordFailure())
                val encoded = decoy.encode()
                open.database.settingsDao().put(SettingEntity(SettingKeys.DECOY_LINK, Base64.getEncoder().encodeToString(encoded)))
                encoded.fill(0)
                guard.recordSuccess()
                UnlockResult.Success
            } finally {
                opened.filterNotNull().forEach(SlotPayload::wipe)
            }
        }
    }

    override suspend fun withDecoyDatabase(block: suspend (AppDatabase) -> Unit): Boolean = withContext(dispatcher) {
        // Holding the mutex keeps the decoy from being unlocked or erased meanwhile.
        mutex.withLock {
            val payload = linkedPayload() ?: return@withLock false
            val database = databases.open(FILE_NAMES[payload.fileIndex], payload.dbKey.copyOf())
            payload.wipe()
            try {
                block(database)
            } finally {
                database.close()
            }
            true
        }
    }

    override suspend fun decoyPayload(): ByteArray? = withContext(dispatcher) {
        mutex.withLock { linkedPayload()?.let { payload -> payload.encode().also { payload.wipe() } } }
    }

    private suspend fun linkedPayload(): SlotPayload? {
        val open = _session.value?.takeUnless { it.isDecoy } ?: return null
        val link = open.database.settingsDao().get(SettingKeys.DECOY_LINK) ?: return null
        val payload = SlotPayload.decode(Base64.getDecoder().decode(link))
        check(payload.isDecoy && payload.fileIndex != open.fileIndex) { "Bad link" }
        return payload
    }

    override fun lock() {
        _session.getAndUpdateToNull()?.close()
    }

    override suspend fun erase() = withContext(dispatcher) {
        mutex.withLock {
            lock()
            FILE_NAMES.forEach(databases::delete)
            metadataFile.delete()
            guard.reset()
            _isSetUp.value = false
        }
    }

    private fun readMetadata(): VaultMetadata =
        VaultMetadata.decode(checkNotNull(metadataFile.read()) { "Vault not set up" })

    private fun openSession(payload: SlotPayload) {
        lock()
        val database = databases.open(FILE_NAMES[payload.fileIndex], payload.dbKey.copyOf())
        _session.value = VaultSession(database, payload.isDecoy, payload.fileIndex, payload.encode())
        payload.wipe()
    }

    private fun MutableStateFlow<VaultSession?>.getAndUpdateToNull(): VaultSession? {
        while (true) {
            val current = value
            if (compareAndSet(current, null)) return current
        }
    }

    companion object {
        val FILE_NAMES = listOf("vault_a.db", "vault_b.db")
    }
}
