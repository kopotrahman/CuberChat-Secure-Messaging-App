package com.cuberchat.messenger.data.push

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.MessageFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.domain.transport.Receipt
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import timber.log.Timber

/**
 * Writes "delivered" receipts for messages waiting on the server using only
 * routing metadata. Nothing is decrypted or stored: the ciphertext stays on the
 * server until the real vault is unlocked.
 */
@Singleton
class LockedDeliveryAcknowledger @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val transport: MessageTransport,
) {
    suspend fun acknowledgePending(selfId: String) {
        val pending = firebaseCall {
            firestore.collectionGroup(FirestoreSchema.MESSAGES)
                .whereEqualTo(MessageFields.RECIPIENT_ID, selfId)
                .get()
                .await()
                .documents
        }
        for (doc in pending) {
            val conversationId = doc.reference.parent.parent?.id ?: continue
            val senderId = doc.getString(MessageFields.SENDER_ID) ?: continue
            runCatching {
                transport.sendReceipt(Receipt(conversationId, doc.id, senderId, selfId, MessageStatus.DELIVERED))
            }.onFailure { Timber.w("Delivered receipt failed: %s", it.javaClass.simpleName) }
        }
    }
}
