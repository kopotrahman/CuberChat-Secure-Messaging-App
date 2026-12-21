package com.cuberchat.messenger.data.auth

import com.cuberchat.messenger.data.relay.RelayException
import com.cuberchat.messenger.data.relay.RelayHttp
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.repository.PasswordResetRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Password reset through the relay: Firebase itself can only email a reset
 * link, and setting a password for a signed-out user needs admin credentials,
 * which must never ship in the APK.
 */
@Singleton
class RelayPasswordResetRepository @Inject constructor(private val relay: RelayHttp) : PasswordResetRepository {

    override suspend fun requestCode(email: String) = call(
        "/v1/password-reset/request",
        Json.encodeToString(RequestBody.serializer(), RequestBody(InputValidator.normalizeEmail(email))),
    )

    override suspend fun confirm(email: String, code: String, newPassword: String) = call(
        "/v1/password-reset/confirm",
        Json.encodeToString(
            ConfirmBody.serializer(),
            ConfirmBody(InputValidator.normalizeEmail(email), code, newPassword),
        ),
    )

    private suspend fun call(path: String, body: String) {
        if (!relay.isConfigured) throw DomainError.ServiceUnavailable()
        try {
            relay.post(path, body, idToken = null)
        } catch (e: IOException) {
            throw e.toResetError()
        }
    }

    @Serializable private data class RequestBody(val email: String)

    @Serializable private data class ConfirmBody(val email: String, val code: String, val newPassword: String)
}

/** Maps the relay's error codes (push-relay/src/passwordReset.ts) to [DomainError]s. */
internal fun IOException.toResetError(): DomainError = when {
    this !is RelayException -> DomainError.Network(this)
    code == "invalid_code" -> DomainError.InvalidResetCode(this)
    code == "weak_password" -> DomainError.WeakPassword(this)
    status == 429 -> DomainError.TooManyRequests(this)
    status == 503 -> DomainError.ServiceUnavailable(this)
    else -> DomainError.Unknown(this)
}
