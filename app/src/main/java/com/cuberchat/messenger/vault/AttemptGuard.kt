package com.cuberchat.messenger.vault

import com.cuberchat.messenger.domain.Clock
import java.nio.ByteBuffer

/**
 * Persisted wrong-PIN rate limiting with exponential backoff.
 *
 * The first [FREE_ATTEMPTS] failures are free; after that each failure doubles
 * the wait, starting at 30 s and capped at 1 h. State survives restarts because
 * it lives in an encrypted file, not in memory.
 */
class AttemptGuard(private val file: EncryptedFile, private val clock: Clock) {

    private data class State(val failures: Int, val lockedUntil: Long)

    /** Milliseconds until another attempt is allowed (0 = now). */
    @Synchronized
    fun remainingLockoutMs(): Long {
        val state = load()
        val remaining = state.lockedUntil - clock.now()
        // If the clock was moved back past the lockout start, don't let that shorten nor lengthen it unboundedly.
        return remaining.coerceIn(0, delayFor(state.failures))
    }

    /** @return the new lockout in milliseconds (0 if the next attempt is immediate). */
    @Synchronized
    fun recordFailure(): Long {
        val failures = load().failures + 1
        val delay = delayFor(failures)
        save(State(failures, clock.now() + delay))
        return delay
    }

    @Synchronized
    fun recordSuccess() = save(State(0, 0))

    fun reset() = file.delete()

    private fun load(): State = runCatching {
        val bytes = file.read() ?: return State(0, 0)
        val buffer = ByteBuffer.wrap(bytes)
        State(buffer.getInt(), buffer.getLong())
    }.getOrElse {
        // An unreadable file must never grant free attempts: assume the worst recent state.
        State(MAX_TRACKED_FAILURES, clock.now() + MAX_DELAY_MS)
    }

    private fun save(state: State) {
        file.write(ByteBuffer.allocate(Int.SIZE_BYTES + Long.SIZE_BYTES).putInt(state.failures).putLong(state.lockedUntil).array())
    }

    companion object {
        const val FREE_ATTEMPTS = 4
        const val BASE_DELAY_MS = 30_000L
        const val MAX_DELAY_MS = 60 * 60_000L
        private const val MAX_TRACKED_FAILURES = 64

        fun delayFor(failures: Int): Long {
            if (failures <= FREE_ATTEMPTS) return 0
            val exponent = (failures - FREE_ATTEMPTS - 1).coerceAtMost(20)
            return (BASE_DELAY_MS shl exponent).coerceAtMost(MAX_DELAY_MS)
        }
    }
}
