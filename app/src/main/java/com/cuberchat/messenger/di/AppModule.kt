package com.cuberchat.messenger.di

import android.content.Context
import com.cuberchat.messenger.BuildConfig
import com.cuberchat.messenger.data.local.VaultDatabaseFactory
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.vault.AttemptGuard
import com.cuberchat.messenger.vault.DefaultVaultManager
import com.cuberchat.messenger.vault.EncryptedFile
import com.cuberchat.messenger.vault.MetaCipher
import com.cuberchat.messenger.vault.SlotCrypto
import com.cuberchat.messenger.vault.VaultInitializer
import com.cuberchat.messenger.vault.VaultManager
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideFirebaseAuth(@ApplicationContext context: Context): FirebaseAuth {
        ensureFirebaseApp(context)
        return FirebaseAuth.getInstance()
    }

    /**
     * Memory-only cache: Firestore never writes ciphertext or routing metadata
     * to an unencrypted on-disk cache. Room + SQLCipher is the local store.
     */
    @Provides
    @Singleton
    fun provideFirestore(@ApplicationContext context: Context): FirebaseFirestore {
        ensureFirebaseApp(context)
        return FirebaseFirestore.getInstance().apply {
            firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
        }
    }

    /**
     * Without app/google-services.json, [FirebaseApp.initializeApp] returns null (it does
     * not throw). Debug builds then start with placeholder options so the UI can run, but
     * every Firebase call fails. Release builds must never ship like that, so they stop here.
     */
    private fun ensureFirebaseApp(context: Context) {
        if (FirebaseApp.getApps(context).isNotEmpty()) return
        if (FirebaseApp.initializeApp(context) != null) return
        check(BuildConfig.DEBUG) { "Firebase is not configured: add app/google-services.json" }
        Timber.w("app/google-services.json is missing: sign-in, messaging and push will not work")
        FirebaseApp.initializeApp(context, placeholderFirebaseOptions())
    }

    /** Not real credentials. The key only matches the 39-character format Firebase validates. */
    private fun placeholderFirebaseOptions(): FirebaseOptions = FirebaseOptions.Builder()
        .setApplicationId("1:100000000000:android:0000000000000000000000")
        .setApiKey("AIzaSyDummyKeyForFallbackInitialization")
        .setProjectId("cuberchat-fallback")
        .setGcmSenderId("100000000000")
        .build()

    @Provides
    @Singleton
    fun provideVaultManager(
        @ApplicationContext context: Context,
        metaCipher: MetaCipher,
        databases: VaultDatabaseFactory,
        initializer: VaultInitializer,
        clock: Clock,
    ): VaultManager {
        // noBackupFilesDir: never included in backups even if backup were enabled.
        val dir = File(context.noBackupFilesDir, "vault")
        return DefaultVaultManager(
            slotCrypto = SlotCrypto(),
            metadataFile = EncryptedFile(File(dir, "vault.meta"), metaCipher),
            guard = AttemptGuard(EncryptedFile(File(dir, "guard.bin"), metaCipher), clock),
            databases = databases,
            initializer = initializer,
            dispatcher = Dispatchers.Default,
        )
    }
}
