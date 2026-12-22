package com.cuberchat.messenger.data.chat

import com.cuberchat.messenger.domain.model.AttachmentLimits
import com.cuberchat.messenger.domain.model.Draft
import com.cuberchat.messenger.domain.model.GeoPoint
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.transport.MessageContent
import java.util.Base64

/** How a message body sits in the local database: a kind, a short text and, for photos and voice, bytes. */
class StoredContent(val kind: MessageKind, val text: String, val data: ByteArray? = null)

fun Draft.toStored(): StoredContent = when (this) {
    is Draft.Text -> StoredContent(MessageKind.TEXT, body)
    is Draft.Photo -> StoredContent(MessageKind.PHOTO, "", jpeg.checked())
    is Draft.Voice -> StoredContent(MessageKind.VOICE, durationMs.toString(), audio.checked())
    is Draft.Location -> StoredContent(MessageKind.LOCATION, point.encode())
}

/**
 * The body of a received message, or null for control messages.
 * @throws IllegalArgumentException if the sender's app sent something unusable.
 */
fun MessageContent.toStored(): StoredContent? = when (this) {
    is MessageContent.Text -> StoredContent(MessageKind.TEXT, body)
    is MessageContent.Photo -> StoredContent(MessageKind.PHOTO, "", decoded(data))
    is MessageContent.Voice ->
        StoredContent(MessageKind.VOICE, durationMs.coerceIn(0, AttachmentLimits.MAX_VOICE_MS).toString(), decoded(data))
    is MessageContent.Location -> StoredContent(MessageKind.LOCATION, GeoPoint(latitude, longitude).encode())
    is MessageContent.TimerChange -> null
}

fun StoredContent.toMessageContent(expiresInSeconds: Long): MessageContent = when (kind) {
    MessageKind.TEXT -> MessageContent.Text(text, expiresInSeconds)
    MessageKind.PHOTO -> MessageContent.Photo(encoded(), expiresInSeconds)
    MessageKind.VOICE -> MessageContent.Voice(encoded(), text.toLongOrNull() ?: 0, expiresInSeconds)
    MessageKind.LOCATION -> {
        val point = requireNotNull(GeoPoint.parse(text)) { "Bad location" }
        MessageContent.Location(point.latitude, point.longitude, expiresInSeconds)
    }
    MessageKind.SYSTEM -> throw IllegalArgumentException("System notices are never sent")
}

private fun StoredContent.encoded(): String = Base64.getEncoder().encodeToString(requireNotNull(data) { "Missing attachment" })

private fun decoded(data: String): ByteArray = Base64.getDecoder().decode(data).checked()

private fun ByteArray.checked(): ByteArray = apply {
    require(size in 1..AttachmentLimits.MAX_BYTES) { "Bad attachment size" }
}
