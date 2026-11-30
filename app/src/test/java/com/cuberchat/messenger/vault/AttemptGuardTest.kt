package com.cuberchat.messenger.vault

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AttemptGuardTest {

    @get:Rule val tmp = TemporaryFolder()

    private val clock = FakeClock()
    private val file by lazy { File(tmp.root, "guard.bin") }
    private fun guard() = AttemptGuard(EncryptedFile(file, FakeMetaCipher()), clock)

    @Test
    fun `delay schedule is free then exponential and capped`() {
        repeat(AttemptGuard.FREE_ATTEMPTS + 1) { assertEquals(0L, AttemptGuard.delayFor(it)) }
        assertEquals(30_000L, AttemptGuard.delayFor(5))
        assertEquals(60_000L, AttemptGuard.delayFor(6))
        assertEquals(120_000L, AttemptGuard.delayFor(7))
        assertEquals(AttemptGuard.MAX_DELAY_MS, AttemptGuard.delayFor(50))
    }

    @Test
    fun `lockout survives a restart and expires with time`() {
        repeat(5) { guard().recordFailure() }
        assertEquals(30_000L, guard().remainingLockoutMs())
        clock.time += 10_000
        assertEquals(20_000L, guard().remainingLockoutMs())
        clock.time += 20_000
        assertEquals(0L, guard().remainingLockoutMs())
    }

    @Test
    fun `success resets the counter`() {
        repeat(5) { guard().recordFailure() }
        guard().recordSuccess()
        assertEquals(0L, guard().remainingLockoutMs())
        assertEquals(0L, guard().recordFailure())
    }

    @Test
    fun `moving the clock back cannot extend nor skip past the cap`() {
        repeat(5) { guard().recordFailure() }
        clock.time -= 10 * 60_000
        assertTrue(guard().remainingLockoutMs() <= 30_000L)
    }

    @Test
    fun `corrupted state file fails closed`() {
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(AttemptGuard.MAX_DELAY_MS, guard().remainingLockoutMs())
    }
}
