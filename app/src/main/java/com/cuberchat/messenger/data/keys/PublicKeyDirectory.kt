package com.cuberchat.messenger.data.keys

import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.LocalWriter
import com.cuberchat.messenger.data.local.requireDatabase
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.SystemEvents
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.vault.VaultManager
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contacts' identity public keys. Keys are cached in the encrypted local
 * database; a changed key clears the contact's "verified" flag and leaves a
 * "safety number changed" notice in the conversation.
 */
@Singleton
class PublicKeyDirectory @Inject constructor(
    private val vault: VaultManager,
    private val users: UserRepository,
    private val writer: LocalWriter,
) {
    /** @throws DomainError.RecipientKeyMissing if the user never published a key. */
    suspend fun publicKeyFor(uid: String): ByteArray {
        val cached = vault.requireDatabase().contactDao().get(uid)?.publicKey
        val key = cached ?: refresh(uid) ?: throw DomainError.RecipientKeyMissing()
        return Base64.getDecoder().decode(key)
    }

    /** Fetches the published key and updates the cache. @return the current key, or null if none is published. */
    suspend fun refresh(uid: String): String? {
        val remote = users.getPublicKey(uid) ?: return null
        val dao = vault.requireDatabase().contactDao()
        val local = dao.get(uid)
        when {
            local == null -> {
                val profile = users.getProfile(uid)
                dao.insertIfAbsent(
                    ContactEntity(uid, profile?.email.orEmpty(), profile?.displayName ?: UNKNOWN_NAME, remote, verified = false),
                )
            }
            local.publicKey == null -> dao.replaceKey(uid, remote)
            local.publicKey != remote -> {
                dao.replaceKey(uid, remote)
                writer.addSystemEvent(uid, SystemEvents.KEY_CHANGED)
            }
        }
        return remote
    }

    companion object {
        const val UNKNOWN_NAME = "Unknown"
    }
}
