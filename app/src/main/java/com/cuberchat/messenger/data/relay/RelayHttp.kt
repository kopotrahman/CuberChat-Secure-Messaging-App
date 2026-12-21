package com.cuberchat.messenger.data.relay

import com.cuberchat.messenger.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The relay answered with an error: its HTTP [status] and short, non-sensitive [code]. */
class RelayException(val status: Int, val code: String?) : IOException("Relay HTTP $status") {
    /** 4xx: retrying the same request cannot succeed. */
    val isRejection: Boolean get() = status in 400..499
}

/** Minimal JSON-over-HTTPS client for the relay (`push-relay/`). */
@Singleton
class RelayHttp @Inject constructor() {
    private val baseUrl: String = BuildConfig.PUSH_RELAY_URL

    val isConfigured: Boolean get() = baseUrl.isNotEmpty()

    /**
     * POSTs [body] and returns the response body.
     * @param idToken Firebase ID token, or null for endpoints used while signed out.
     * @throws RelayException if the relay answers with an error
     * @throws IOException if it cannot be reached
     */
    suspend fun post(path: String, body: String, idToken: String?): String = withContext(Dispatchers.IO) {
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            idToken?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) throw RelayException(status, errorCode(connection))
            connection.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }

    private fun errorCode(connection: HttpURLConnection): String? = runCatching {
        val text = connection.errorStream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: return null
        json.decodeFromString(ErrorBody.serializer(), text).error
    }.getOrNull()

    @Serializable private data class ErrorBody(val error: String? = null)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val TIMEOUT_MS = 10_000
    }
}
