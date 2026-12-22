package com.cuberchat.messenger.domain.transport

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What is encrypted inside a message. Control messages (timer changes) travel
 * through the same encrypted channel, so the server cannot tell them apart.
 */
@Serializable
sealed interface MessageContent {
    @Serializable
    @SerialName("text")
    data class Text(
        val body: String,
        /** Disappearing timer in force when sent (0 = keep). */
        val expiresInSeconds: Long = 0,
    ) : MessageContent

    /** [data] is a base64 JPEG. */
    @Serializable
    @SerialName("photo")
    data class Photo(val data: String, val expiresInSeconds: Long = 0) : MessageContent

    /** [data] is base64 AAC (ADTS) audio. */
    @Serializable
    @SerialName("voice")
    data class Voice(val data: String, val durationMs: Long, val expiresInSeconds: Long = 0) : MessageContent

    @Serializable
    @SerialName("location")
    data class Location(val latitude: Double, val longitude: Double, val expiresInSeconds: Long = 0) : MessageContent

    @Serializable
    @SerialName("timer")
    data class TimerChange(val seconds: Long) : MessageContent

    /** Disappearing timer of this message in seconds; 0 = keep. */
    val timerSeconds: Long
        get() = when (this) {
            is Text -> expiresInSeconds
            is Photo -> expiresInSeconds
            is Voice -> expiresInSeconds
            is Location -> expiresInSeconds
            is TimerChange -> 0
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "t" }

        fun encode(content: MessageContent): String = json.encodeToString(serializer(), content)

        fun decode(raw: String): MessageContent = json.decodeFromString(serializer(), raw)
    }
}
