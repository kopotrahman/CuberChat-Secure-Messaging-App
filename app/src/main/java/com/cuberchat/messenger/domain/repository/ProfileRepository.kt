package com.cuberchat.messenger.domain.repository

import com.cuberchat.messenger.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * The signed-in user's own profile, read from the open vault.
 * All failures surface as [com.cuberchat.messenger.domain.model.DomainError].
 */
interface ProfileRepository {
    /** Null while locked or signed out. */
    fun observe(): Flow<UserProfile?>

    suspend fun updateName(name: String)

    suspend fun updateAbout(about: String)

    /** [photo] is a base64 JPEG (see ProfilePhotoEncoder), or null to remove it. */
    suspend fun updatePhoto(photo: String?)
}
