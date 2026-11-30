package com.cuberchat.messenger.vault

import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enables/disables biometric unlock for the open vault.
 *
 * Only the REAL vault can be bound to biometrics. In the decoy, [enable]
 * reports failure exactly as an unavailable sensor would, so the decoy cannot
 * be bound by an attacker and never reveals itself.
 */
@Singleton
class BiometricEnrollment @Inject constructor(
    private val vault: VaultManager,
    private val key: BiometricVaultKey,
) {
    /** Set by first-run setup (default ON); consumed once the app is unlocked. */
    @Volatile var offerAfterSetup: Boolean = false

    fun isAvailable(): Boolean = key.isAvailable()

    fun isEnabled(): Boolean = key.isEnabled()

    fun prepareCipher(): Cipher = key.encryptCipher()

    /** @return true if biometric unlock is now bound to the open (real) vault. */
    fun enable(authenticatedCipher: Cipher): Boolean {
        val session = vault.session.value ?: return false
        if (session.isDecoy) {
            key.disable()
            return false
        }
        key.enable(authenticatedCipher, session.payloadCopy())
        return true
    }

    fun disable() = key.disable()
}
