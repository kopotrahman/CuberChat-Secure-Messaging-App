package com.cuberchat.messenger.data.contacts

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.ContactFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.data.firebase.toDomainError
import com.cuberchat.messenger.domain.model.UserProfile
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** The account's contact list on the server, so it survives reinstalls. Used by the real vault only. */
@Singleton
class FirestoreContactsRemote @Inject constructor(private val firestore: FirebaseFirestore) {

    private fun contactsOf(ownerId: String) = firestore
        .collection(FirestoreSchema.USERS).document(ownerId)
        .collection(FirestoreSchema.CONTACTS)

    suspend fun add(ownerId: String, contact: UserProfile) = firebaseCall {
        contactsOf(ownerId).document(contact.uid).set(
            mapOf(
                ContactFields.UID to contact.uid,
                ContactFields.EMAIL to contact.email,
                ContactFields.DISPLAY_NAME to contact.displayName,
                ContactFields.ADDED_AT to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
    }

    fun observe(ownerId: String): Flow<List<UserProfile>> = callbackFlow {
        val registration = contactsOf(ownerId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error.toDomainError())
                return@addSnapshotListener
            }
            trySend(
                snapshot?.documents.orEmpty().mapNotNull { doc ->
                    UserProfile(
                        uid = doc.getString(ContactFields.UID) ?: return@mapNotNull null,
                        email = doc.getString(ContactFields.EMAIL).orEmpty(),
                        displayName = doc.getString(ContactFields.DISPLAY_NAME).orEmpty(),
                    )
                },
            )
        }
        awaitClose { registration.remove() }
    }
}
