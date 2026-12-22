package com.cuberchat.messenger.domain.repository

import kotlinx.coroutines.flow.Flow

/** Email/password authentication. All failures surface as [com.cuberchat.messenger.domain.model.DomainError]. */
interface AuthRepository {
    /** Emits the signed-in user's UID, or null when signed out. */
    val currentUserId: Flow<String?>

    /** Synchronous snapshot of [currentUserId]. */
    fun currentUserIdOrNull(): String?

    fun currentEmailOrNull(): String?

    /** Signs in and makes sure the user's profile document exists. */
    suspend fun signIn(email: String, password: String)

    /** Creates the account and its `users/{uid}` profile document. */
    suspend fun signUp(email: String, password: String, displayName: String)

    fun signOut()
}
