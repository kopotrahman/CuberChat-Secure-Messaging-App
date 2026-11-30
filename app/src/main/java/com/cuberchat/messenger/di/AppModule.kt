package com.cuberchat.messenger.di

import android.content.Context
import com.cuberchat.messenger.data.local.VaultDatabaseFactory
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.vault.AttemptGuard
import com.cuberchat.messenger.vault.DefaultVaultManager
import com.cuberchat.messenger.vault.EncryptedFile
import com.cuberchat.messenger.vault.MetaCipher
import com.cuberchat.messenger.vault.SlotCrypto
import com.cuberchat.messenger.vault.VaultInitializer
import com.cuberchat.messenger.vault.VaultManager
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

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    /**
     * Memory-only cache: Firestore never writes ciphertext or routing metadata
     * to an unencrypted on-disk cache. Room + SQLCipher is the local store.
     */
    @Provides
    @Singleton
    fun provideFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
    }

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
