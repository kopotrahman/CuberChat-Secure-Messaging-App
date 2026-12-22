package com.cuberchat.messenger.data.user

import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.SettingEntity
import com.cuberchat.messenger.data.local.databaseFlow
import com.cuberchat.messenger.data.local.requireSession
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.ProfileRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.vault.SettingKeys
import com.cuberchat.messenger.vault.VaultManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the user's own profile in the open vault's settings. The real vault
 * publishes edits to `users/{uid}`; the decoy only changes its own copy, so an
 * edit made there looks normal but never reaches the server.
 */
@Singleton
class VaultProfileRepository @Inject constructor(
    private val vault: VaultManager,
    private val auth: AuthRepository,
    private val users: UserRepository,
) : ProfileRepository {

    override fun observe(): Flow<UserProfile?> = vault.databaseFlow(null) { db ->
        val settings = db.settingsDao()
        combine(
            settings.observe(SettingKeys.PROFILE_NAME),
            settings.observe(SettingKeys.PROFILE_ABOUT),
            settings.observe(SettingKeys.PROFILE_PHOTO),
        ) { name, about, photo ->
            val uid = auth.currentUserIdOrNull() ?: return@combine null
            val email = auth.currentEmailOrNull().orEmpty()
            UserProfile(
                uid = uid,
                email = email,
                // Same fallback as a new account's profile, so an unedited decoy looks ordinary.
                displayName = name ?: email.substringBefore('@'),
                about = about.orEmpty(),
                photo = photo?.takeIf { it.isNotEmpty() },
            )
        }
    }

    override suspend fun updateName(name: String) =
        save(SettingKeys.PROFILE_NAME, name.trim()) { users.updateDisplayName(it, name.trim()) }

    override suspend fun updateAbout(about: String) =
        save(SettingKeys.PROFILE_ABOUT, about.trim()) { users.updateAbout(it, about.trim()) }

    override suspend fun updatePhoto(photo: String?) =
        save(SettingKeys.PROFILE_PHOTO, photo.orEmpty()) { users.updatePhoto(it, photo) }

    /** Copies the published profile into the real vault's [db]. */
    suspend fun pull(db: AppDatabase, uid: String) {
        val profile = users.getProfile(uid) ?: return
        db.settingsDao().put(SettingEntity(SettingKeys.PROFILE_NAME, profile.displayName))
        db.settingsDao().put(SettingEntity(SettingKeys.PROFILE_ABOUT, profile.about))
        db.settingsDao().put(SettingEntity(SettingKeys.PROFILE_PHOTO, profile.photo.orEmpty()))
    }

    private suspend fun save(key: String, value: String, publish: suspend (uid: String) -> Unit) {
        val session = vault.requireSession()
        if (!session.isDecoy) {
            val uid = auth.currentUserIdOrNull() ?: throw DomainError.PermissionDenied()
            // Firestore waits forever while offline; tell the user instead.
            withTimeoutOrNull(PUBLISH_TIMEOUT_MS) { publish(uid) } ?: throw DomainError.Network()
        }
        session.database.settingsDao().put(SettingEntity(key, value))
    }

    private companion object {
        const val PUBLISH_TIMEOUT_MS = 15_000L
    }
}
