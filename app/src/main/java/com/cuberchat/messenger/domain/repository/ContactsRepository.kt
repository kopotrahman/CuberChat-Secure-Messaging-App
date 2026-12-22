package com.cuberchat.messenger.domain.repository

import com.cuberchat.messenger.domain.model.Contact
import kotlinx.coroutines.flow.Flow

/** Contacts of the open vault. Reads come from the encrypted local database only. */
interface ContactsRepository {
    fun observeContacts(): Flow<List<Contact>>

    fun observeContact(uid: String): Flow<Contact?>

    /** The contact's cached identity public key (base64 Tink public keyset), or null if unknown. */
    fun observePublicKey(uid: String): Flow<String?>

    /**
     * Looks up a user by email and adds them to the contacts.
     *
     * @throws com.cuberchat.messenger.domain.model.DomainError.UserNotFound if nobody has that email.
     * @throws com.cuberchat.messenger.domain.model.DomainError.CannotAddSelf for the user's own email.
     */
    suspend fun addContactByEmail(email: String): Contact

    suspend fun setVerified(uid: String, verified: Boolean)

    /**
     * Re-fetches the contact's profile and published key; a key change clears
     * verification. No-op in the decoy vault.
     */
    suspend fun refresh(uid: String)
}
