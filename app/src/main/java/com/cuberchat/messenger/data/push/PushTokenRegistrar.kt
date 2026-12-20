package com.cuberchat.messenger.data.push

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.DeviceFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Stores this device's FCM token at `users/{uid}/private/device`, readable only
 * by its owner and by the push relay (service account). Single device per account.
 */
@Singleton
class PushTokenRegistrar @Inject constructor(private val firestore: FirebaseFirestore) {

    private fun deviceDoc(uid: String) = firestore.collection(FirestoreSchema.USERS).document(uid)
        .collection(FirestoreSchema.PRIVATE).document(FirestoreSchema.DEVICE_DOC)

    suspend fun registerCurrentToken(uid: String) {
        register(uid, FirebaseMessaging.getInstance().token.await())
    }

    suspend fun register(uid: String, token: String) = firebaseCall {
        deviceDoc(uid).set(
            mapOf(DeviceFields.FCM_TOKEN to token, DeviceFields.UPDATED_AT to FieldValue.serverTimestamp()),
        ).await()
        Unit
    }

    /** Stops pushes to this device (sign-out / erase). */
    suspend fun unregister(uid: String) {
        firebaseCall { deviceDoc(uid).delete().await() }
        runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
    }
}
