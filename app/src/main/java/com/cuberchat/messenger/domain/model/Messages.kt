package com.cuberchat.messenger.domain.model

/** Delivery state. Order matters: a status only ever moves forward (see [rank]). */
enum class MessageStatus {
    PENDING, FAILED, SENT, DELIVERED, READ;

    val rank: Int get() = when (this) {
        PENDING, FAILED -> 0
        SENT -> 1
        DELIVERED -> 2
        READ -> 3
    }
}

enum class MessageKind {
    TEXT,

    /** Its bytes are a JPEG attachment. */
    PHOTO,

    /** Its bytes are an audio attachment; the text is the length in milliseconds. */
    VOICE,

    /** The text is a [GeoPoint]. */
    LOCATION,

    /** A local notice; the text is a [SystemEvents] code. */
    SYSTEM,
}

/** A message as the UI sees it, read from the encrypted local database. */
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val isOutgoing: Boolean,
    val kind: MessageKind,
    val text: String,
    val sentAt: Long,
    val status: MessageStatus,
    val expiresAt: Long?,
)

data class Contact(
    val uid: String,
    val email: String,
    val displayName: String,
    val hasKey: Boolean,
    val verified: Boolean,
    val about: String,
    val photo: String?,
)

data class ConversationSummary(
    val conversationId: String,
    val peerId: String,
    val peerName: String,
    val peerVerified: Boolean,
    val peerPhoto: String?,
    val lastActivityAt: Long?,
    val unreadCount: Int,
    val timerSeconds: Long,
)

/** Disappearing-message timer choices, in seconds (0 = off). */
object DisappearingTimer {
    val OPTIONS: List<Long> = listOf(0L, 30L, 5 * 60L, 60 * 60L, 24 * 60 * 60L, 7 * 24 * 60 * 60L)

    fun isValid(seconds: Long): Boolean = seconds in OPTIONS
}
