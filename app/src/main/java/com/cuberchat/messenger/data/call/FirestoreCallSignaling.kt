package com.cuberchat.messenger.data.call

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.CallFields
import com.cuberchat.messenger.data.firebase.FirestoreSchema.CandidateFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.data.firebase.toDomainError
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.call.CallPolicy
import com.cuberchat.messenger.domain.call.RemoteCallStatus
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** A call document as read from Firestore. [offer] and [answer] are still encrypted. */
data class CallRecord(
    val callId: String,
    val callerId: String,
    val calleeId: String,
    val status: RemoteCallStatus,
    val offer: String,
    val answer: String?,
    val createdAt: Long?,
)

/** One encrypted ICE candidate. */
data class CandidateRecord(val id: String, val senderId: String, val payload: String)

/**
 * Call signaling over Firestore (works on the free Spark plan). Documents hold
 * only routing metadata and ciphertext; see the `calls` rules in firestore.rules.
 */
@Singleton
class FirestoreCallSignaling @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val clock: Clock,
) {
    private fun call(callId: String) = firestore.collection(FirestoreSchema.CALLS).document(callId)

    private fun expireAt() = Timestamp(Date(clock.now() + CallPolicy.SERVER_LIFETIME_MS))

    suspend fun create(callId: String, callerId: String, calleeId: String, scheme: String, offer: String) = firebaseCall {
        call(callId).set(
            mapOf(
                CallFields.CALLER_ID to callerId,
                CallFields.CALLEE_ID to calleeId,
                CallFields.SCHEME to scheme,
                CallFields.OFFER to offer,
                CallFields.STATUS to RemoteCallStatus.RINGING.wire,
                CallFields.CREATED_AT to FieldValue.serverTimestamp(),
                CallFields.UPDATED_AT to FieldValue.serverTimestamp(),
                CallFields.EXPIRE_AT to expireAt(),
            ),
        ).await()
        Unit
    }

    suspend fun answer(callId: String, answer: String) = firebaseCall {
        call(callId).update(
            mapOf(
                CallFields.STATUS to RemoteCallStatus.ACCEPTED.wire,
                CallFields.ANSWER to answer,
                CallFields.UPDATED_AT to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
    }

    suspend fun setStatus(callId: String, status: RemoteCallStatus) = firebaseCall {
        call(callId).update(
            mapOf(CallFields.STATUS to status.wire, CallFields.UPDATED_AT to FieldValue.serverTimestamp()),
        ).await()
        Unit
    }

    suspend fun addCandidate(callId: String, candidateId: String, senderId: String, payload: String) = firebaseCall {
        call(callId).collection(FirestoreSchema.CANDIDATES).document(candidateId).set(
            mapOf(
                CandidateFields.SENDER_ID to senderId,
                CandidateFields.PAYLOAD to payload,
                CandidateFields.CREATED_AT to FieldValue.serverTimestamp(),
                CandidateFields.EXPIRE_AT to expireAt(),
            ),
        ).await()
        Unit
    }

    /** Emits the call document on every change, or null once it is deleted. */
    fun observe(callId: String): Flow<CallRecord?> = callbackFlow {
        val registration = call(callId).addSnapshotListener { snapshot, error ->
            when {
                error != null -> close(error.toDomainError())
                snapshot != null -> trySend(if (snapshot.exists()) snapshot.toCallRecord() else null)
            }
        }
        awaitClose { registration.remove() }
    }

    /** Calls addressed to [selfId] that are still ringing. */
    fun incoming(selfId: String): Flow<List<CallRecord>> = callbackFlow {
        val registration = firestore.collection(FirestoreSchema.CALLS)
            .whereEqualTo(CallFields.CALLEE_ID, selfId)
            .addSnapshotListener { snapshot, error ->
                when {
                    error != null -> close(error.toDomainError())
                    snapshot != null -> trySend(
                        snapshot.documents.mapNotNull { it.toCallRecord() }.filter { it.status == RemoteCallStatus.RINGING },
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    /** ICE candidates written by [senderId]. Emits the full current set on every change. */
    fun candidates(callId: String, senderId: String): Flow<List<CandidateRecord>> = callbackFlow {
        val registration = call(callId).collection(FirestoreSchema.CANDIDATES)
            .whereEqualTo(CandidateFields.SENDER_ID, senderId)
            .addSnapshotListener { snapshot, error ->
                when {
                    error != null -> close(error.toDomainError())
                    snapshot != null -> trySend(
                        snapshot.documents.mapNotNull { doc ->
                            CandidateRecord(
                                id = doc.id,
                                senderId = doc.getString(CandidateFields.SENDER_ID) ?: return@mapNotNull null,
                                payload = doc.getString(CandidateFields.PAYLOAD) ?: return@mapNotNull null,
                            )
                        },
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    /** Deletes the call and its candidates. Anything left behind is purged by the relay's cron. */
    suspend fun delete(callId: String) = firebaseCall {
        val candidates = call(callId).collection(FirestoreSchema.CANDIDATES).get().await().documents
        val batch = firestore.batch()
        candidates.forEach { batch.delete(it.reference) }
        batch.delete(call(callId))
        batch.commit().await()
        Unit
    }

    private fun DocumentSnapshot.toCallRecord(): CallRecord? = CallRecord(
        callId = id,
        callerId = getString(CallFields.CALLER_ID) ?: return null,
        calleeId = getString(CallFields.CALLEE_ID) ?: return null,
        status = RemoteCallStatus.fromWire(getString(CallFields.STATUS)) ?: return null,
        offer = getString(CallFields.OFFER) ?: return null,
        answer = getString(CallFields.ANSWER),
        createdAt = getTimestamp(CallFields.CREATED_AT, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
    )
}
