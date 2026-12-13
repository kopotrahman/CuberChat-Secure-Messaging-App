package com.cuberchat.messenger.ui.common

import androidx.annotation.StringRes
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.DomainError

/** User-facing text for a failure. Anything unexpected becomes a generic message. */
@StringRes
fun Throwable.toMessageRes(): Int = when (this) {
    is DomainError.InvalidCredentials -> R.string.error_invalid_credentials
    is DomainError.EmailAlreadyInUse -> R.string.error_email_in_use
    is DomainError.WeakPassword -> R.string.error_weak_password
    is DomainError.Network -> R.string.error_network
    is DomainError.PermissionDenied -> R.string.error_permission
    is DomainError.UserNotFound -> R.string.error_user_not_found
    is DomainError.CannotAddSelf -> R.string.error_cannot_add_self
    is DomainError.RecipientKeyMissing -> R.string.error_recipient_key_missing
    is DomainError.VaultLocked -> R.string.error_vault_locked
    else -> R.string.error_unknown
}
