package com.cuberchat.messenger.domain.model

/**
 * Public profile of a CuberChat user, stored at `users/{uid}`.
 *
 * [email] is always stored lower-cased so that search-by-email is an exact match.
 * [photo] is a small base64 JPEG.
 */
data class UserProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val about: String = "",
    val photo: String? = null,
)
