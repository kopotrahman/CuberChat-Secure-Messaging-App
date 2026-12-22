package com.cuberchat.messenger.domain.model

/** Something the user is about to send. */
sealed interface Draft {
    data class Text(val body: String) : Draft

    /** A JPEG small enough for one encrypted message (see [AttachmentLimits]). */
    class Photo(val jpeg: ByteArray) : Draft

    /** An AAC (ADTS) recording. */
    class Voice(val audio: ByteArray, val durationMs: Long) : Draft

    data class Location(val point: GeoPoint) : Draft
}

object AttachmentLimits {
    /**
     * Attachments travel inside the encrypted message document, which Firestore
     * caps at 1 MiB. Two rounds of base64 turn this into about 855,000
     * characters; firestore.rules allows 900,000.
     */
    const val MAX_BYTES = 480_000
    const val MAX_VOICE_MS = 120_000L
    const val MIN_VOICE_MS = 700L
}
