package com.cuberchat.messenger.data.contacts

import com.cuberchat.messenger.data.keys.PublicKeyDirectory
import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.LocalWriter
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.data.local.requireSession
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.repository.ContactsRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber

@Singleton
class LocalContactsRepository @Inject constructor(
    private val vault: VaultManager,
    private val users: UserRepository,
    private val remote: FirestoreContactsRemote,
    private val keys: PublicKeyDirectory,
    private val writer: LocalWriter,
) : ContactsRepository {

    override fun observeContacts(): Flow<List<Contact>> =
        vault.databaseFlow(emptyList()) { db -> db.contactDao().observeAll().map { list -> list.map { it.toDomain() } } }

    override fun observeContact(uid: String): Flow<Contact?> =
        vault.databaseFlow(null) { db -> db.contactDao().observe(uid).map { it?.toDomain() } }

    override fun observePublicKey(uid: String): Flow<String?> =
        vault.databaseFlow(null) { db -> db.contactDao().observe(uid).map { it?.publicKey } }

    override suspend fun addContactByEmail(email: String): Contact {
        val session = vault.requireSession()
        val selfId = writer.selfId()
        val profile = users.findByEmail(email) ?: throw DomainError.UserNotFound()
        if (profile.uid == selfId) throw DomainError.CannotAddSelf()

        val dao = session.database.contactDao()
        dao.insertIfAbsent(ContactEntity(profile.uid, profile.email, profile.displayName, publicKey = null, verified = false))
        dao.updateProfile(profile.uid, profile.email, profile.displayName, profile.about, profile.photo)

        // The decoy vault never writes to the account's server-side data.
        if (!session.isDecoy) {
            remote.add(selfId, profile)
            runCatching { keys.refresh(profile.uid) }
                .onFailure { Timber.w("Key fetch for new contact failed: %s", it.javaClass.simpleName) }
        }
        return checkNotNull(dao.get(profile.uid)).toDomain()
    }

    override suspend fun setVerified(uid: String, verified: Boolean) {
        vault.requireSession().database.contactDao().setVerified(uid, verified)
    }

    override suspend fun refresh(uid: String) {
        val session = vault.requireSession()
        if (session.isDecoy) return
        keys.refresh(uid)
        users.getProfile(uid)?.let {
            session.database.contactDao().updateProfile(uid, it.email, it.displayName, it.about, it.photo)
        }
    }
}

internal fun ContactEntity.toDomain() = Contact(
    uid = uid,
    email = email,
    displayName = displayName,
    hasKey = publicKey != null,
    verified = verified,
    about = about,
    photo = photo,
)
