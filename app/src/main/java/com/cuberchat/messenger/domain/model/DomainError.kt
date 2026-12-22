package com.cuberchat.messenger.domain.model

/**
 * Failures the UI knows how to explain. The data layer translates every
 * backend exception into one of these, so no Firebase types leak upward.
 */
sealed class DomainError(cause: Throwable? = null) : Exception(cause) {
    class InvalidCredentials(cause: Throwable? = null) : DomainError(cause)
    class EmailAlreadyInUse(cause: Throwable? = null) : DomainError(cause)
    class WeakPassword(cause: Throwable? = null) : DomainError(cause)
    /** The emailed password reset code is wrong, expired or already used. */
    class InvalidResetCode(cause: Throwable? = null) : DomainError(cause)
    class TooManyRequests(cause: Throwable? = null) : DomainError(cause)
    /** A server feature that has not been set up (e.g. no relay URL in this build). */
    class ServiceUnavailable(cause: Throwable? = null) : DomainError(cause)
    class Network(cause: Throwable? = null) : DomainError(cause)
    class PermissionDenied(cause: Throwable? = null) : DomainError(cause)
    /** The chosen picture could not be read. */
    class InvalidImage(cause: Throwable? = null) : DomainError(cause)
    /** Location is off, or no fix arrived in time. */
    class LocationUnavailable : DomainError()
    class UserNotFound : DomainError()
    class CannotAddSelf : DomainError()
    /** The recipient has not published an encryption key yet. */
    class RecipientKeyMissing : DomainError()
    /** The vault is locked; data cannot be read or written. */
    class VaultLocked : DomainError()
    class Unknown(cause: Throwable? = null) : DomainError(cause)
}
