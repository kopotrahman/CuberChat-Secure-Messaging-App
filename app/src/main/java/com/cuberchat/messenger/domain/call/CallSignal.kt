package com.cuberchat.messenger.domain.call

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * WebRTC signaling, encrypted end to end before it is written to Firestore.
 * The SDP carries the DTLS certificate fingerprints that key the media
 * encryption (DTLS-SRTP), so it must never travel in the clear.
 */
@Serializable
sealed interface CallSignal {
    @Serializable
    @SerialName("offer")
    data class Offer(val sdp: String, val video: Boolean) : CallSignal

    @Serializable
    @SerialName("answer")
    data class Answer(val sdp: String) : CallSignal

    @Serializable
    @SerialName("ice")
    data class Ice(val sdpMid: String?, val sdpMLineIndex: Int, val candidate: String) : CallSignal

    companion object {
        private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "t" }

        fun encode(signal: CallSignal): String = json.encodeToString(serializer(), signal)

        fun decode(raw: String): CallSignal = json.decodeFromString(serializer(), raw)
    }
}

/** Which part of a call a ciphertext belongs to; bound into its associated data. */
object CallSignalPart {
    const val OFFER = "offer"
    const val ANSWER = "answer"

    fun ice(candidateId: String) = "ice:$candidateId"
}
