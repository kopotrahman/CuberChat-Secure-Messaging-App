package com.cuberchat.messenger.data.presence

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.PresenceFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.data.firebase.toDomainError
import com.cuberchat.messenger.domain.model.Presence
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** `presence/{uid}`: readable only by people in that user's contact list (see firestore.rules). */
class FirestorePresence @Inject constructor(private val firestore: FirebaseFirestore) {

    private fun presenceOf(uid: String) = firestore.collection(FirestoreSchema.PRESENCE).document(uid)

    suspend fun publish(uid: String, online: Boolean) = firebaseCall {
        presenceOf(uid).set(
            mapOf(PresenceFields.ONLINE to online, PresenceFields.LAST_SEEN to FieldValue.serverTimestamp()),
        ).await()
        Unit
    }

    suspend fun remove(uid: String) = firebaseCall {
        presenceOf(uid).delete().await()
        Unit
    }

    fun observe(uid: String): Flow<Presence?> = callbackFlow {
        val registration = presenceOf(uid).addSnapshotListener { snapshot, error ->
            if (error != null) close(error.toDomainError()) else trySend(snapshot?.toPresence())
        }
        awaitClose { registration.remove() }
    }

    private fun DocumentSnapshot.toPresence(): Presence? = Presence(
        online = getBoolean(PresenceFields.ONLINE) ?: return null,
        lastSeenAt = getTimestamp(PresenceFields.LAST_SEEN)?.toDate()?.time ?: return null,
    )
}
