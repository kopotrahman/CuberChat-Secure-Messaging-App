package com.cuberchat.messenger.data.user

import com.cuberchat.messenger.data.firebase.FirestoreSchema
import com.cuberchat.messenger.data.firebase.FirestoreSchema.UserFields
import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

@Singleton
class FirestoreUserRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
) : UserRepository {

    private val users get() = firestore.collection(FirestoreSchema.USERS)

    private val emailIndex get() = firestore.collection(FirestoreSchema.EMAIL_INDEX)

    override suspend fun createProfile(profile: UserProfile) = firebaseCall {
        val email = InputValidator.normalizeEmail(profile.email)
        firestore.batch()
            .set(
                users.document(profile.uid),
                mapOf(
                    UserFields.UID to profile.uid,
                    UserFields.EMAIL to email,
                    UserFields.DISPLAY_NAME to profile.displayName,
                    UserFields.CREATED_AT to FieldValue.serverTimestamp(),
                ),
            )
            .set(emailIndex.document(emailHash(email)), mapOf(UserFields.UID to profile.uid))
            .commit()
            .await()
        Unit
    }

    override suspend fun ensureProfile(uid: String, email: String, fallbackDisplayName: String) {
        val exists = firebaseCall { users.document(uid).get().await().exists() }
        if (!exists) {
            createProfile(UserProfile(uid = uid, email = email, displayName = fallbackDisplayName))
        }
    }

    /** Exact-match only: the index is keyed by a hash, and listing it is forbidden by the rules. */
    override suspend fun findByEmail(email: String): UserProfile? = firebaseCall {
        val uid = emailIndex.document(emailHash(InputValidator.normalizeEmail(email))).get().await()
            .getString(UserFields.UID) ?: return@firebaseCall null
        users.document(uid).get().await().toUserProfile()
    }

    override suspend fun getProfile(uid: String): UserProfile? = firebaseCall {
        users.document(uid).get().await().toUserProfile()
    }

    override suspend fun updateDisplayName(uid: String, displayName: String) =
        updateField(uid, UserFields.DISPLAY_NAME, displayName)

    override suspend fun updateAbout(uid: String, about: String) = updateField(uid, UserFields.ABOUT, about)

    override suspend fun updatePhoto(uid: String, photo: String?) =
        updateField(uid, UserFields.PHOTO, photo ?: FieldValue.delete())

    private suspend fun updateField(uid: String, field: String, value: Any) = firebaseCall {
        users.document(uid).update(field, value).await()
        Unit
    }

    override suspend fun getPublicKey(uid: String): String? = firebaseCall {
        users.document(uid).get().await().getString(UserFields.PUBLIC_KEY)
    }

    override suspend fun publishPublicKey(uid: String, publicKey: String) = firebaseCall {
        users.document(uid).set(mapOf(UserFields.PUBLIC_KEY to publicKey), SetOptions.merge()).await()
        Unit
    }
}

/** Lower-case hex SHA-256 of a normalized email; must match `hashing.sha256` in firestore.rules. */
internal fun emailHash(normalizedEmail: String): String =
    MessageDigest.getInstance("SHA-256").digest(normalizedEmail.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

internal fun DocumentSnapshot.toUserProfile(): UserProfile? {
    val uid = getString(UserFields.UID) ?: return null
    val email = getString(UserFields.EMAIL) ?: return null
    val displayName = getString(UserFields.DISPLAY_NAME) ?: return null
    return UserProfile(
        uid = uid,
        email = email,
        displayName = displayName,
        about = getString(UserFields.ABOUT).orEmpty(),
        photo = getString(UserFields.PHOTO),
    )
}
