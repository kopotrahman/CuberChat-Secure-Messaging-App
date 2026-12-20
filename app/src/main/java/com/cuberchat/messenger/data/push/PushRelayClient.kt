package com.cuberchat.messenger.data.push

import com.cuberchat.messenger.BuildConfig
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.call.IceServerConfig
import com.google.firebase.auth.FirebaseAuth
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

/**
 * Talks to the push relay (`push-relay/`, a Cloudflare Worker), which replaces
 * the Cloud Function so pushes work on Firebase's free Spark plan.
 *
 * The relay needs only document IDs. It checks with the caller's Firebase ID
 * token that the caller wrote the document, then sends the recipient a
 * content-free data push through the FCM HTTP v1 API. The service-account key
 * that FCM requires stays in the relay and never ships in the APK.
 *
 * Every call is best-effort: a failed push only delays delivery until the
 * recipient opens the app or the periodic inbox check runs.
 */
@Singleton
class PushRelayClient @Inject constructor(
    private val auth: FirebaseAuth,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val baseUrl: String = BuildConfig.PUSH_RELAY_URL

    val isConfigured: Boolean get() = baseUrl.isNotEmpty()

    /** Rings the recipient's phone about a message the caller just wrote. Returns immediately. */
    fun notifyMessage(conversationId: String, messageId: String) =
        fire("/v1/notify/message", json.encodeToString(MessageBody.serializer(), MessageBody(conversationId, messageId)))

    /** Wakes the callee's phone for a call the caller just placed. Returns immediately. */
    fun notifyCall(callId: String) = fire("/v1/notify/call", json.encodeToString(CallBody.serializer(), CallBody(callId)))

    /** STUN (and TURN, if the relay has a TURN key) servers, or null if the relay is unavailable. */
    suspend fun iceServers(): List<IceServerConfig>? {
        if (!isConfigured) return null
        return runCatching {
            val body = post("/v1/ice-servers", "{}")
            json.decodeFromString(IceResponse.serializer(), body).iceServers
                .filter { it.urls.isNotEmpty() }
                .map { IceServerConfig(it.urls, it.username, it.credential) }
        }.onFailure { if (it is CancellationException) throw it; log("ICE servers", it) }.getOrNull()
    }

    private fun fire(path: String, body: String) {
        if (!isConfigured) return
        scope.launch {
            repeat(ATTEMPTS) { attempt ->
                try {
                    post(path, body)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RelayRejected) {
                    // 4xx: retrying the same request cannot succeed.
                    log("Push", e)
                    return@launch
                } catch (e: Exception) {
                    log("Push", e)
                    delay(RETRY_DELAY_MS * (attempt + 1))
                }
            }
        }
    }

    private suspend fun post(path: String, body: String): String {
        val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: throw IOException("Signed out")
        return withContext(Dispatchers.IO) {
            val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                when {
                    status in 200..299 -> connection.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
                    status in 400..499 -> throw RelayRejected(status)
                    else -> throw IOException("Relay HTTP $status")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    // Only the failure type and status: never tokens, IDs or bodies.
    private fun log(what: String, error: Throwable) = Timber.w("%s relay call failed: %s", what, error.javaClass.simpleName)

    private class RelayRejected(status: Int) : IOException("Relay HTTP $status")

    @Serializable private data class MessageBody(val conversationId: String, val messageId: String)

    @Serializable private data class CallBody(val callId: String)

    @Serializable private data class IceResponse(val iceServers: List<IceServerDto> = emptyList())

    @Serializable private data class IceServerDto(
        val urls: List<String> = emptyList(),
        val username: String? = null,
        val credential: String? = null,
    )

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val ATTEMPTS = 3
        const val RETRY_DELAY_MS = 2_000L
        const val TIMEOUT_MS = 10_000
    }
}
