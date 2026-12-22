package com.cuberchat.messenger.vault

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Biometric unlock for one vault: the real one, or the decoy if the user chose
 * that in the real one (see [BiometricEnrollment]).
 *
 * That vault's slot payload is encrypted with a Keystore AES key that
 * requires a strong biometric per use ([KeyGenParameterSpec.Builder.setUserAuthenticationRequired])
 * and is invalidated when new biometrics are enrolled. The [Cipher] is released
 * only through `BiometricPrompt.CryptoObject`.
 */
@Singleton
class BiometricVaultKey @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val blob = File(context.noBackupFilesDir, "vault/bio.blob")

    fun isAvailable(): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun isEnabled(): Boolean = blob.exists() && keyStore().containsAlias(ALIAS)

    /** A fresh key and an ENCRYPT cipher to pass to BiometricPrompt when enabling. */
    fun encryptCipher(): Cipher {
        disable()
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, generateKey()) }
    }

    /** Call with the cipher BiometricPrompt authenticated. Wipes [payload]. */
    fun enable(authenticatedCipher: Cipher, payload: ByteArray) {
        try {
            val sealed = authenticatedCipher.iv + authenticatedCipher.doFinal(payload)
            blob.parentFile?.mkdirs()
            blob.writeBytes(sealed)
        } finally {
            payload.fill(0)
        }
    }

    /** A DECRYPT cipher for the lock screen, or null if biometric unlock is off or was invalidated. */
    fun decryptCipher(): Cipher? {
        if (!isEnabled()) return null
        val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: return null
        val iv = blob.readBytes().copyOfRange(0, IV_BYTES)
        return try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            disable()
            null
        }
    }

    /** Decrypts the stored slot payload with the cipher BiometricPrompt authenticated. */
    fun open(authenticatedCipher: Cipher): ByteArray {
        val sealed = blob.readBytes()
        return authenticatedCipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    fun disable() {
        blob.delete()
        runCatching { keyStore().deleteEntry(ALIAS) }
    }

    private fun generateKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun keyStore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "cuberchat_vault_biometric"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
