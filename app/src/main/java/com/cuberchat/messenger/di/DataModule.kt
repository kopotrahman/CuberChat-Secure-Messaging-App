package com.cuberchat.messenger.di

import com.cuberchat.messenger.crypto.AndroidIdentityKeyProvider
import com.cuberchat.messenger.crypto.CryptoService
import com.cuberchat.messenger.crypto.HpkeCryptoService
import com.cuberchat.messenger.crypto.IdentityKeyProvider
import com.cuberchat.messenger.data.auth.FirebaseAuthRepository
import com.cuberchat.messenger.data.auth.RelayPasswordResetRepository
import com.cuberchat.messenger.data.chat.LocalChatRepository
import com.cuberchat.messenger.data.contacts.LocalContactsRepository
import com.cuberchat.messenger.data.local.SqlCipherDatabaseFactory
import com.cuberchat.messenger.data.local.VaultDatabaseFactory
import com.cuberchat.messenger.data.transport.FirestoreMessageTransport
import com.cuberchat.messenger.data.transport.HpkePayloadCodec
import com.cuberchat.messenger.data.transport.PayloadCodec
import com.cuberchat.messenger.data.user.FirestoreUserRepository
import com.cuberchat.messenger.data.user.VaultProfileRepository
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.SystemClock
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.PasswordResetRepository
import com.cuberchat.messenger.domain.repository.ChatRepository
import com.cuberchat.messenger.domain.repository.ContactsRepository
import com.cuberchat.messenger.domain.repository.ProfileRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.vault.DefaultVaultInitializer
import com.cuberchat.messenger.vault.KeystoreMetaCipher
import com.cuberchat.messenger.vault.MetaCipher
import com.cuberchat.messenger.vault.VaultInitializer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds abstract fun bindClock(impl: SystemClock): Clock

    @Binds abstract fun bindAuthRepository(impl: FirebaseAuthRepository): AuthRepository
    @Binds abstract fun bindPasswordReset(impl: RelayPasswordResetRepository): PasswordResetRepository

    @Binds abstract fun bindUserRepository(impl: FirestoreUserRepository): UserRepository

    @Binds abstract fun bindProfileRepository(impl: VaultProfileRepository): ProfileRepository

    @Binds abstract fun bindContactsRepository(impl: LocalContactsRepository): ContactsRepository

    @Binds abstract fun bindChatRepository(impl: LocalChatRepository): ChatRepository

    @Binds abstract fun bindMessageTransport(impl: FirestoreMessageTransport): MessageTransport

    @Binds abstract fun bindPayloadCodec(impl: HpkePayloadCodec): PayloadCodec

    @Binds abstract fun bindCryptoService(impl: HpkeCryptoService): CryptoService

    @Binds abstract fun bindIdentityKeyProvider(impl: AndroidIdentityKeyProvider): IdentityKeyProvider

    @Binds abstract fun bindDatabaseFactory(impl: SqlCipherDatabaseFactory): VaultDatabaseFactory

    @Binds abstract fun bindMetaCipher(impl: KeystoreMetaCipher): MetaCipher

    @Binds abstract fun bindVaultInitializer(impl: DefaultVaultInitializer): VaultInitializer
}
