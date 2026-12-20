package com.cuberchat.messenger.data.push

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.MessageFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.domain.transport.Receipt
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import timber.log.Timber

/** Routing metadata of a message waiting on the server. Never its content. */
data class PendingMessage(val conversationId: String, val id: String, val senderId: String)

/**
 * Looks at messages waiting on the server using only routing metadata.
 * Nothing is decrypted or stored: the ciphertext stays on the server until the
 * real vault is unlocked.
 */
@Singleton
class LockedDeliveryAcknowledger @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val transport: MessageTransport,
    private val clock: Clock,
) {
    /**
     * @return messages addressed to [selfId] that are still waiting. Expired
     * ones are deleted on the way: without a billing account Firestore's TTL
     * policy does not run, and the recipient is allowed to delete its messages.
     */
    suspend fun pending(selfId: String): List<PendingMessage> {
        val documents = firebaseCall {
            firestore.collectionGroup(FirestoreSchema.MESSAGES)
                .whereEqualTo(MessageFields.RECIPIENT_ID, selfId)
                .get()
                .await()
                .documents
        }
        val now = clock.now()
        return documents.mapNotNull { doc ->
            val conversationId = doc.reference.parent.parent?.id ?: return@mapNotNull null
            val senderId = doc.getString(MessageFields.SENDER_ID) ?: return@mapNotNull null
            val expireAt = doc.getTimestamp(MessageFields.EXPIRE_AT)?.toDate()?.time
            if (expireAt != null && expireAt <= now) {
                runCatching { transport.deleteFromServer(conversationId, doc.id) }
                    .onFailure { Timber.w("Expired delete failed: %s", it.javaClass.simpleName) }
                null
            } else {
                PendingMessage(conversationId, doc.id, senderId)
            }
        }
    }

    /** Writes "delivered" receipts so the sender sees ✓✓ while this phone is still locked. */
    suspend fun acknowledge(selfId: String, messages: List<PendingMessage>) {
        for (message in messages) {
            runCatching {
                transport.sendReceipt(
                    Receipt(message.conversationId, message.id, message.senderId, selfId, MessageStatus.DELIVERED),
                )
            }.onFailure { Timber.w("Delivered receipt failed: %s", it.javaClass.simpleName) }
        }
    }
}
