package com.cuberchat.messenger.domain.validation

/** Client-side input checks. Firestore rules enforce the same limits server-side. */
object InputValidator {
    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_DISPLAY_NAME_LENGTH = 50
    const val MAX_ABOUT_LENGTH = 139
    const val MAX_MESSAGE_LENGTH = 4000

    // Deliberately simple: Firebase Auth does the authoritative check.
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(normalizeEmail(email))

    fun isValidPassword(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

    fun isValidDisplayName(name: String): Boolean =
        name.trim().length in 1..MAX_DISPLAY_NAME_LENGTH

    fun isValidMessage(text: String): Boolean =
        text.isNotBlank() && text.length <= MAX_MESSAGE_LENGTH
}
