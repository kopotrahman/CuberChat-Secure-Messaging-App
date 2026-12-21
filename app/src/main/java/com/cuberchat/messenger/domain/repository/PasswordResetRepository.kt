package com.cuberchat.messenger.domain.repository

/**
 * Resets a forgotten account password with a code sent by email.
 * All failures surface as [com.cuberchat.messenger.domain.model.DomainError].
 */
interface PasswordResetRepository {
    /** Emails a code. Succeeds even if no such account exists, so accounts cannot be probed. */
    suspend fun requestCode(email: String)

    /** Sets [newPassword] if [code] is the latest unexpired code for [email]. */
    suspend fun confirm(email: String, code: String, newPassword: String)
}
