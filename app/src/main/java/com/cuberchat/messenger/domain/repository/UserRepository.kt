package com.cuberchat.messenger.domain.repository

import com.cuberchat.messenger.domain.model.UserProfile

/** Access to `users/{uid}` profile documents. */
interface UserRepository {
    suspend fun createProfile(profile: UserProfile)

    /** Creates a profile for [uid] only if none exists yet (repairs interrupted sign-ups). */
    suspend fun ensureProfile(uid: String, email: String, fallbackDisplayName: String)

    /** Exact, case-insensitive lookup. Returns null when no user has that email. */
    suspend fun findByEmail(email: String): UserProfile?

    suspend fun getProfile(uid: String): UserProfile?

    suspend fun updateDisplayName(uid: String, displayName: String)

    suspend fun updateAbout(uid: String, about: String)

    /** Null removes the photo. */
    suspend fun updatePhoto(uid: String, photo: String?)

    /** The user's published identity public key (base64 Tink public keyset), or null. */
    suspend fun getPublicKey(uid: String): String?

    suspend fun publishPublicKey(uid: String, publicKey: String)
}
