package com.cuberchat.messenger.crypto

import android.content.Context
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton

/** Supplies this device's identity keyset (the HPKE private key). */
interface IdentityKeyProvider {
    /** Returns the keyset, generating it on first use. */
    fun keysetHandle(): KeysetHandle

    /** Permanently destroys the identity key (sign-out / erase). */
    fun destroy()
}

/**
 * Stores the identity keyset in SharedPreferences, encrypted by a non-exportable
 * Android Keystore master key (Tink's [AndroidKeysetManager]).
 */
@Singleton
class AndroidIdentityKeyProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : IdentityKeyProvider {

    @Volatile private var cached: KeysetHandle? = null

    @Synchronized
    override fun keysetHandle(): KeysetHandle = cached ?: AndroidKeysetManager.Builder()
        .withSharedPref(context, KEYSET_NAME, PREFS_FILE)
        .withKeyTemplate(KeyTemplate.createFrom(HpkeCryptoService.PARAMETERS))
        .withMasterKeyUri(MASTER_KEY_URI)
        .build()
        .keysetHandle
        .also { cached = it }

    @Synchronized
    override fun destroy() {
        cached = null
        context.deleteSharedPreferences(PREFS_FILE)
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(MASTER_KEY_ALIAS)
        }
    }

    private companion object {
        const val PREFS_FILE = "identity_keyset_prefs"
        const val KEYSET_NAME = "identity_keyset"
        const val MASTER_KEY_ALIAS = "cuberchat_identity_master"
        const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
