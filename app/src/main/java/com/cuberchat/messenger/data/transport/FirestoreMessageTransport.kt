package com.cuberchat.messenger.data.transport

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.ConversationFields
import com.cuberchat.messenger.data.firebase.FirestoreSchema.MessageFields
import com.cuberchat.messenger.data.firebase.FirestoreSchema.ReceiptFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.data.firebase.toDomainError
import com.cuberchat.messenger.data.push.PushRelayClient
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.ConversationIds
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.transport.IncomingMessage
import com.cuberchat.messenger.domain.transport.MessageContent
import com.cuberchat.messenger.domain.transport.MessageTransport
import com.cuberchat.messenger.domain.transport.OutgoingMessage
import com.cuberchat.messenger.domain.transport.Receipt
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import timber.log.Timber

/**
 * [MessageTransport] over Firestore. Documents hold only routing metadata and
 * the [PayloadCodec] output (HPKE ciphertext); never plaintext.
 */
@Singleton
class FirestoreMessageTransport @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val codec: PayloadCodec,
    private val clock: Clock,
    private val pushRelay: PushRelayClient,
) : MessageTransport {

    private fun conversation(id: String) = firestore.collection(FirestoreSchema.CONVERSATIONS).document(id)

    override suspend fun send(message: OutgoingMessage) {
        val context = EnvelopeContext(message.conversationId, message.id, message.senderId, message.recipientId)
        val payload = codec.encode(MessageContent.encode(message.content), context)
        val conversationRef = conversation(message.conversationId)
        firebaseCall {
            firestore.batch()
                .set(
                    conversationRef,
                    mapOf(
                        ConversationFields.PARTICIPANTS to ConversationIds.participants(message.conversationId),
                        ConversationFields.UPDATED_AT to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                )
                .set(
                    conversationRef.collection(FirestoreSchema.MESSAGES).document(message.id),
                    mapOf(
                        MessageFields.SENDER_ID to message.senderId,
                        MessageFields.RECIPIENT_ID to message.recipientId,
                        MessageFields.SCHEME to codec.scheme,
                        MessageFields.PAYLOAD to payload,
                        MessageFields.SENT_AT to FieldValue.serverTimestamp(),
                        MessageFields.EXPIRE_AT to Timestamp(Date(clock.now() + serverLifetimeMs(message.content))),
                    ),
                )
                .commit()
                .await()
        }
        // Acknowledged by the server: ask the relay to wake the recipient (content-free push).
        pushRelay.notifyMessage(message.conversationId, message.id)
    }

    override fun incoming(selfId: String): Flow<List<IncomingMessage>> =
        firestore.collectionGroup(FirestoreSchema.MESSAGES)
            .whereEqualTo(MessageFields.RECIPIENT_ID, selfId)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toIncoming(selfId) } }

    override suspend fun deleteFromServer(conversationId: String, messageId: String) = firebaseCall {
        conversation(conversationId).collection(FirestoreSchema.MESSAGES).document(messageId).delete().await()
        Unit
    }

    override suspend fun sendReceipt(receipt: Receipt) = firebaseCall {
        conversation(receipt.conversationId).collection(FirestoreSchema.RECEIPTS).document(receipt.messageId).set(
            mapOf(
                ReceiptFields.SENDER_ID to receipt.senderId,
                ReceiptFields.RECIPIENT_ID to receipt.recipientId,
                ReceiptFields.STATUS to receipt.status.name,
                ReceiptFields.UPDATED_AT to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
    }

    override fun receipts(selfId: String): Flow<List<Receipt>> =
        firestore.collectionGroup(FirestoreSchema.RECEIPTS)
            .whereEqualTo(ReceiptFields.SENDER_ID, selfId)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toReceipt() } }

    override suspend fun deleteReceipt(receipt: Receipt) = firebaseCall {
        conversation(receipt.conversationId).collection(FirestoreSchema.RECEIPTS).document(receipt.messageId)
            .delete().await()
        Unit
    }

    private suspend fun DocumentSnapshot.toIncoming(selfId: String): IncomingMessage? {
        val conversationId = reference.parent.parent?.id ?: return null
        val senderId = getString(MessageFields.SENDER_ID) ?: return null
        if (getString(MessageFields.RECIPIENT_ID) != selfId) return null
        val payload = getString(MessageFields.PAYLOAD)
        val sentAt = getTimestamp(MessageFields.SENT_AT)?.toDate()?.time ?: clock.now()
        val content = runCatching {
            check(getString(MessageFields.SCHEME) == codec.scheme && payload != null)
            val context = EnvelopeContext(conversationId, id, senderId, selfId)
            MessageContent.decode(codec.decode(payload, context))
        }.onFailure {
            // Log only the ID and failure type, never payload or plaintext.
            Timber.w("Message %s could not be decrypted (%s)", id, it.javaClass.simpleName)
        }.getOrNull()
        return if (content != null) {
            IncomingMessage.Decrypted(id, conversationId, senderId, sentAt, content)
        } else {
            IncomingMessage.Undecryptable(id, conversationId, senderId)
        }
    }

    private fun DocumentSnapshot.toReceipt(): Receipt? {
        val conversationId = reference.parent.parent?.id ?: return null
        val status = getString(ReceiptFields.STATUS)?.let { runCatching { MessageStatus.valueOf(it) }.getOrNull() }
        return Receipt(
            conversationId = conversationId,
            messageId = id,
            senderId = getString(ReceiptFields.SENDER_ID) ?: return null,
            recipientId = getString(ReceiptFields.RECIPIENT_ID) ?: return null,
            status = status ?: return null,
        )
    }

    private fun Query.snapshots(): Flow<QuerySnapshot> = callbackFlow {
        val registration = addSnapshotListener { snapshot, error ->
            when {
                error != null -> close(error.toDomainError())
                snapshot != null -> trySend(snapshot)
            }
        }
        awaitClose { registration.remove() }
    }

    private companion object {
        /** Undelivered messages are removed by the server's TTL policy after this. */
        const val DEFAULT_SERVER_LIFETIME_MS = 30L * 24 * 60 * 60 * 1000

        fun serverLifetimeMs(content: MessageContent): Long =
            (content as? MessageContent.Text)?.expiresInSeconds?.takeIf { it > 0 }?.times(1000)
                ?: DEFAULT_SERVER_LIFETIME_MS
    }
}
