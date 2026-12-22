package com.cuberchat.messenger.vault

import com.cuberchat.messenger.data.local.AppDatabase
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns the two encrypted vault databases and the PIN slots that unlock them.
 *
 * Callers never learn which file or slot they opened; [VaultSession.isDecoy]
 * is known only in memory, after a successful unlock.
 */
interface VaultManager {
    /** The open vault, or null while locked. */
    val session: StateFlow<VaultSession?>

    /** True once PINs have been set up on this device. */
    val isSetUp: StateFlow<Boolean>

    /**
     * Creates both vaults. [realPin] opens the real vault; [duressPin], if given,
     * opens the decoy. Leaves the real vault unlocked.
     */
    suspend fun setUp(realPin: String, duressPin: String?)

    /** Tries [pin] against both slots. Wrong PINs are rate limited. */
    suspend fun unlock(pin: String): UnlockResult

    /** Opens the vault described by a slot payload released by BiometricPrompt. */
    suspend fun unlockWithPayload(encodedPayload: ByteArray): Boolean

    /** Re-seals the open vault's slot under [newPin]. [currentPin] must open that same vault. */
    suspend fun changePin(currentPin: String, newPin: String): ChangePinResult

    /**
     * Lets the open real vault reach the decoy from now on: [duressPin] must open
     * the decoy slot, whose key is then kept inside the real vault. In the decoy
     * every PIN is answered as wrong, exactly as a mistyped one is in the real vault.
     */
    suspend fun linkDecoy(duressPin: String): UnlockResult

    /** Runs [block] on the decoy database. @return false if the real vault is not open or not linked. */
    suspend fun withDecoyDatabase(block: suspend (AppDatabase) -> Unit): Boolean

    /** The linked decoy's slot payload, for sealing under the biometric key. Caller must wipe it. */
    suspend fun decoyPayload(): ByteArray?

    fun lock()

    /** Locks and permanently deletes both vaults and their metadata. */
    suspend fun erase()
}

sealed interface UnlockResult {
    data object Success : UnlockResult
    data class WrongPin(val lockoutMs: Long) : UnlockResult
    data class LockedOut(val remainingMs: Long) : UnlockResult
}

enum class ChangePinResult { Success, WrongCurrentPin, PinUnavailable, LockedOut }

/** An unlocked vault. Closing it closes the database and wipes key material from memory. */
class VaultSession internal constructor(
    val database: AppDatabase,
    val isDecoy: Boolean,
    internal val fileIndex: Int,
    private val payload: ByteArray,
) {
    /** The encoded slot payload, for sealing under the biometric key. Caller must wipe it. */
    internal fun payloadCopy(): ByteArray = payload.copyOf()

    internal fun close() {
        payload.fill(0)
        database.close()
    }
}
