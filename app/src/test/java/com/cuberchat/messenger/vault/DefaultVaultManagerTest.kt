package com.cuberchat.messenger.vault

import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DefaultVaultManagerTest {

    @get:Rule val tmp = TemporaryFolder()

    private val cipher = FakeMetaCipher()
    private val clock = FakeClock()
    private lateinit var dir: File
    private lateinit var databases: RecordingDatabaseFactory
    private val scope = TestScope()

    private val realPin = "246810"
    private val duressPin = "135791"

    @Before
    fun setUp() {
        dir = tmp.newFolder()
        databases = RecordingDatabaseFactory()
    }

    /** A fresh manager on the same files = an app restart. */
    private fun newManager() = DefaultVaultManager(
        slotCrypto = SlotCrypto(iterations = 1_000),
        metadataFile = EncryptedFile(File(dir, "vault.meta"), cipher),
        guard = AttemptGuard(EncryptedFile(File(dir, "guard.bin"), cipher), clock),
        databases = databases,
        initializer = { _, _ -> },
        dispatcher = StandardTestDispatcher(scope.testScheduler),
    )

    @Test
    fun `each PIN opens only its own vault`() = scope.runTest {
        newManager().apply { setUp(realPin, duressPin); lock() }
        val manager = newManager()

        assertEquals(UnlockResult.Success, manager.unlock(realPin))
        val real = manager.session.value
        assertNotNull(real)
        real!!
        assertFalse(real.isDecoy)
        val realOpen = databases.opened.last()
        manager.lock()

        assertEquals(UnlockResult.Success, manager.unlock(duressPin))
        val decoy = manager.session.value!!
        assertTrue(decoy.isDecoy)
        val decoyOpen = databases.opened.last()

        assertNotEquals(realOpen.fileName, decoyOpen.fileName)
        assertNotEquals(realOpen.key, decoyOpen.key)
        assertEquals(setOf("vault_a.db", "vault_b.db"), setOf(realOpen.fileName, decoyOpen.fileName))
    }

    @Test
    fun `wrong PIN opens nothing`() = scope.runTest {
        newManager().apply { setUp(realPin, duressPin); lock() }
        val manager = newManager()
        val openedBefore = databases.opened.size

        val result = manager.unlock("000000")

        assertTrue(result is UnlockResult.WrongPin)
        assertNull(manager.session.value)
        assertEquals(openedBefore, databases.opened.size)
    }

    @Test
    fun `without a duress PIN only the real PIN opens anything`() = scope.runTest {
        newManager().apply { setUp(realPin, null); lock() }
        val manager = newManager()
        assertTrue(manager.unlock(duressPin) is UnlockResult.WrongPin)
        assertEquals(UnlockResult.Success, manager.unlock(realPin))
        assertFalse(manager.session.value!!.isDecoy)
    }

    @Test
    fun `both vault files are always created`() = scope.runTest {
        newManager().setUp(realPin, null)
        assertEquals(setOf("vault_a.db", "vault_b.db"), databases.opened.map { it.fileName }.toSet())
    }

    @Test
    fun `stored metadata does not distinguish the slots`() = scope.runTest {
        val realPositions = mutableSetOf<Int>()
        val realFiles = mutableSetOf<String>()
        repeat(24) { round ->
            val roundDir = tmp.newFolder("round$round")
            val metaFile = EncryptedFile(File(roundDir, "vault.meta"), cipher)
            val factory = RecordingDatabaseFactory()
            val crypto = SlotCrypto(iterations = 1_000)
            val manager = DefaultVaultManager(
                crypto, metaFile, AttemptGuard(EncryptedFile(File(roundDir, "g"), cipher), clock),
                factory, { _, _ -> }, StandardTestDispatcher(testScheduler),
            )
            manager.setUp(realPin, duressPin)
            realFiles += factory.opened.last().fileName

            val metadata = VaultMetadata.decode(metaFile.read()!!)
            // Identical shape: same salt and sealed sizes, no other fields.
            assertEquals(metadata.slots[0].salt.size, metadata.slots[1].salt.size)
            assertEquals(metadata.slots[0].sealed.size, metadata.slots[1].sealed.size)
            assertEquals(1 + 2 * VaultSlot.ENCODED_BYTES, metaFile.read()!!.size)
            realPositions += metadata.slots.indexOfFirst { crypto.open(realPin, it) != null }
        }
        // The real slot lands in both positions and in both files across setups.
        assertEquals(setOf(0, 1), realPositions)
        assertEquals(setOf("vault_a.db", "vault_b.db"), realFiles)
        // Nothing besides the two databases and the encrypted metadata is named after a vault.
        assertTrue(dir.listFiles().orEmpty().none { it.name.contains("real") || it.name.contains("decoy") })
    }

    @Test
    fun `backoff persists across restarts`() = scope.runTest {
        newManager().apply { setUp(realPin, duressPin); lock() }
        repeat(AttemptGuard.FREE_ATTEMPTS + 1) { newManager().unlock("000000") }

        val afterRestart = newManager()
        val result = afterRestart.unlock(realPin)
        assertTrue("expected lockout, got $result", result is UnlockResult.LockedOut)
        assertNull(afterRestart.session.value)

        clock.time += AttemptGuard.BASE_DELAY_MS
        assertEquals(UnlockResult.Success, newManager().unlock(realPin))
    }

    @Test
    fun `duress PIN resets backoff like the real PIN`() = scope.runTest {
        newManager().apply { setUp(realPin, duressPin); lock() }
        repeat(AttemptGuard.FREE_ATTEMPTS) { newManager().unlock("000000") }
        assertEquals(UnlockResult.Success, newManager().unlock(duressPin))
        // Counter was reset: the next wrong PIN is free again.
        assertEquals(UnlockResult.WrongPin(0), newManager().unlock("000000"))
    }

    @Test
    fun `change PIN re-seals only the open vault`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, duressPin) }
        assertEquals(ChangePinResult.Success, manager.changePin(realPin, "112233"))
        manager.lock()

        val restarted = newManager()
        assertTrue(restarted.unlock(realPin) is UnlockResult.WrongPin)
        assertEquals(UnlockResult.Success, restarted.unlock("112233"))
        assertFalse(restarted.session.value!!.isDecoy)
        restarted.lock()
        assertEquals(UnlockResult.Success, restarted.unlock(duressPin))
        assertTrue(restarted.session.value!!.isDecoy)
    }

    @Test
    fun `change PIN refuses the other vault's PIN and is rate limited`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, duressPin); lock() }
        manager.unlock(duressPin)
        assertEquals(ChangePinResult.PinUnavailable, manager.changePin(duressPin, realPin))
        assertEquals(ChangePinResult.WrongCurrentPin, manager.changePin(realPin, "999999"))
        repeat(AttemptGuard.FREE_ATTEMPTS) { manager.changePin("000000", "999999") }
        assertEquals(ChangePinResult.LockedOut, manager.changePin(duressPin, "999999"))
    }

    @Test
    fun `the real vault reaches the decoy only after the duress PIN was entered`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, duressPin); lock() }
        manager.unlock(realPin)
        assertFalse(manager.withDecoyDatabase { })
        assertNull(manager.decoyPayload())
        assertEquals(UnlockResult.WrongPin(0), manager.linkDecoy(realPin))
        assertEquals(UnlockResult.WrongPin(0), manager.linkDecoy("000000"))
        assertFalse(manager.withDecoyDatabase { })

        assertEquals(UnlockResult.Success, manager.linkDecoy(duressPin))
        manager.lock()
        assertFalse(manager.withDecoyDatabase { })

        // Remembered inside the real vault, across restarts.
        val restarted = newManager().apply { unlock(realPin) }
        val realFile = databases.opened.last().fileName
        assertTrue(restarted.withDecoyDatabase { })
        assertNotEquals(realFile, databases.opened.last().fileName)
        val payload = restarted.decoyPayload()!!
        restarted.lock()
        restarted.unlockWithPayload(payload)
        assertTrue(restarted.session.value!!.isDecoy)
    }

    @Test
    fun `in the decoy every PIN looks wrong and the attempts are limited`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, duressPin); lock() }
        manager.unlock(duressPin)
        assertEquals(UnlockResult.WrongPin(0), manager.linkDecoy(duressPin))
        assertEquals(UnlockResult.WrongPin(0), manager.linkDecoy(realPin))
        assertFalse(manager.withDecoyDatabase { })
        assertNull(manager.decoyPayload())
        repeat(AttemptGuard.FREE_ATTEMPTS - 1) { manager.linkDecoy("000000") }
        assertTrue(manager.linkDecoy(duressPin) is UnlockResult.LockedOut)
    }

    @Test
    fun `without a duress PIN there is nothing to link`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, null) }
        assertEquals(UnlockResult.WrongPin(0), manager.linkDecoy(duressPin))
    }

    @Test
    fun `erase removes the vault`() = scope.runTest {
        val manager = newManager().apply { setUp(realPin, duressPin) }
        manager.erase()
        assertNull(manager.session.value)
        assertFalse(manager.isSetUp.value)
        assertFalse(File(dir, "vault.meta").exists())
        assertTrue(databases.deleted.containsAll(listOf("vault_a.db", "vault_b.db")))
    }

    @Test
    fun `production KDF meets the iteration floor`() {
        assertTrue(SlotCrypto.PBKDF2_ITERATIONS >= 310_000)
    }
}
