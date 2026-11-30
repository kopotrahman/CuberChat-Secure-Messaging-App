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

    @Serializable
    @SerialName("timer")
    data class TimerChange(val seconds: Long) : MessageContent

    companion object {
        private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "t" }

        fun encode(content: MessageContent): String = json.encodeToString(serializer(), content)

        fun decode(raw: String): MessageContent = json.decodeFromString(serializer(), raw)
    }
}
