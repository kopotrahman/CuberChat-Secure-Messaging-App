package com.cuberchat.messenger.data.firebase

/**
 * Collection and field names. Keep in sync with `firestore.rules` and `push-relay/src/`.
 *
 * ```
 * emailIndex/{sha256(email)}                    { uid } (exact-match lookup, no listing)
 * users/{uid}                                   UserFields (public profile + identity public key)
 * users/{uid}/private/device                    DeviceFields (FCM token, owner-only)
 * users/{uid}/contacts/{contactUid}             ContactFields
 * conversations/{lowUid_highUid}                ConversationFields
 * conversations/{id}/messages/{messageId}       MessageFields (ciphertext only)
 * conversations/{id}/receipts/{messageId}       ReceiptFields
 * presence/{uid}                                PresenceFields (readable by the user's contacts)
 * calls/{callId}                                CallFields (encrypted SDP offer/answer)
 * calls/{callId}/candidates/{candidateId}       CandidateFields (encrypted ICE candidate)
 * ```
 */
internal object FirestoreSchema {
    const val USERS = "users"
    /** `emailIndex/{sha256(lower-cased email)}` -> { uid }. Lookup by exact email only; not listable. */
    const val EMAIL_INDEX = "emailIndex"
    const val PRIVATE = "private"
    const val DEVICE_DOC = "device"
    const val CONTACTS = "contacts"
    const val CONVERSATIONS = "conversations"
    const val MESSAGES = "messages"
    const val RECEIPTS = "receipts"
    const val PRESENCE = "presence"
    const val CALLS = "calls"
    const val CANDIDATES = "candidates"

    object UserFields {
        const val UID = "uid"
        const val EMAIL = "email"
        const val DISPLAY_NAME = "displayName"
        const val CREATED_AT = "createdAt"
        const val PUBLIC_KEY = "publicKey"
        const val ABOUT = "about"
        /** Small base64 JPEG. */
        const val PHOTO = "photo"
    }

    object DeviceFields {
        const val FCM_TOKEN = "fcmToken"
        const val UPDATED_AT = "updatedAt"
    }

    object ContactFields {
        const val UID = "uid"
        const val EMAIL = "email"
        const val DISPLAY_NAME = "displayName"
        const val ADDED_AT = "addedAt"
    }

    object ConversationFields {
        const val PARTICIPANTS = "participants"
        const val UPDATED_AT = "updatedAt"
    }

    object MessageFields {
        const val SENDER_ID = "senderId"
        const val RECIPIENT_ID = "recipientId"
        const val SCHEME = "scheme"
        const val PAYLOAD = "payload"
        const val SENT_AT = "sentAt"
        /** Firestore TTL policy field: the server deletes the document after this time. */
        const val EXPIRE_AT = "expireAt"
    }

    /** `calls/{callId}`: one 1:1 call's signaling. offer/answer are HPKE ciphertext. */
    object CallFields {
        const val CALLER_ID = "callerId"
        const val CALLEE_ID = "calleeId"
        const val SCHEME = "scheme"
        const val OFFER = "offer"
        const val ANSWER = "answer"
        const val STATUS = "status"
        const val CREATED_AT = "createdAt"
        const val UPDATED_AT = "updatedAt"
        /** Purged by the push relay's cron after this time. */
        const val EXPIRE_AT = "expireAt"
    }

    /** `calls/{callId}/candidates/{candidateId}`: one HPKE-encrypted ICE candidate. */
    object CandidateFields {
        const val SENDER_ID = "senderId"
        const val PAYLOAD = "payload"
        const val CREATED_AT = "createdAt"
        const val EXPIRE_AT = "expireAt"
    }

    object PresenceFields {
        const val ONLINE = "online"
        const val LAST_SEEN = "lastSeen"
    }

    object ReceiptFields {
        const val SENDER_ID = "senderId"
        const val RECIPIENT_ID = "recipientId"
        const val STATUS = "status"
        const val UPDATED_AT = "updatedAt"
    }
}
