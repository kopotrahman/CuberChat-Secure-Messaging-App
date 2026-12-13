package com.cuberchat.messenger.data.firebase

import com.cuberchat.messenger.domain.model.DomainError
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlin.coroutines.cancellation.CancellationException

/** Translates Firebase exceptions into [DomainError]s. */
internal fun Throwable.toDomainError(): DomainError = when (this) {
    is DomainError -> this
    // Must precede InvalidCredentials: WeakPassword is a subclass of it.
    is FirebaseAuthWeakPasswordException -> DomainError.WeakPassword(this)
    is FirebaseAuthInvalidCredentialsException -> DomainError.InvalidCredentials(this)
    is FirebaseAuthInvalidUserException -> DomainError.InvalidCredentials(this)
    is FirebaseAuthUserCollisionException -> DomainError.EmailAlreadyInUse(this)
    is FirebaseNetworkException -> DomainError.Network(this)
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> DomainError.PermissionDenied(this)
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> DomainError.Network(this)
        else -> DomainError.Unknown(this)
    }
    else -> DomainError.Unknown(this)
}

/** Runs a Firebase call, rethrowing failures as [DomainError] while preserving cancellation. */
internal suspend inline fun <T> firebaseCall(crossinline block: suspend () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw e.toDomainError()
    }
