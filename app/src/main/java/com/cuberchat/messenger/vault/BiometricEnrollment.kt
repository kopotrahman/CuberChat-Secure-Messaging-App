package com.cuberchat.messenger.vault

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enables/disables biometric unlock for the open vault.
 *
 * Biometrics open one space. Normally that is the REAL vault; from there the
 * user can point them at the decoy instead ([enableForDecoy]), so a forced
 * fingerprint shows only the decoy. Android never reveals which finger was used,
 * so different fingers cannot open different spaces.
 *
 * In the decoy, [enable] reports failure exactly as an unavailable sensor would,
 * so an attacker cannot change the binding there.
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
    suspend fun enable(authenticatedCipher: Cipher): Boolean {
        val session = vault.session.value ?: return false
        if (session.isDecoy) {
            key.disable()
            return false
        }
        key.enable(authenticatedCipher, session.payloadCopy())
        session.database.rememberTarget(decoy = false)
        return true
    }

    /** Real vault only, after [VaultManager.linkDecoy]. @return true if biometrics now open the decoy. */
    suspend fun enableForDecoy(authenticatedCipher: Cipher): Boolean {
        val session = vault.session.value
        val payload = vault.decoyPayload()
        if (session == null || session.isDecoy || payload == null) {
            payload?.fill(0)
            key.disable()
            return false
        }
        key.enable(authenticatedCipher, payload)
        session.database.rememberTarget(decoy = true)
        return true
    }

    /** Whether biometrics open the decoy. Known only inside the real vault; false everywhere else. */
    suspend fun opensDecoy(): Boolean = isEnabled() &&
        vault.session.value?.database?.settingsDao()?.get(SettingKeys.BIOMETRIC_OPENS_DECOY) == "1"

    private suspend fun AppDatabase.rememberTarget(decoy: Boolean) =
        settingsDao().put(SettingEntity(SettingKeys.BIOMETRIC_OPENS_DECOY, if (decoy) "1" else "0"))

    fun disable() = key.disable()
}
