package com.cuberchat.messenger.data.auth

import com.cuberchat.messenger.data.firebase.firebaseCall
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.google.firebase.auth.FirebaseAuth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

@Singleton
class FirebaseAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val userRepository: UserRepository,
) : AuthRepository {

    override val currentUserId: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override fun currentUserIdOrNull(): String? = auth.currentUser?.uid

    override fun currentEmailOrNull(): String? = auth.currentUser?.email

    override suspend fun signIn(email: String, password: String) {
        val normalizedEmail = InputValidator.normalizeEmail(email)
        val user = firebaseCall {
            auth.signInWithEmailAndPassword(normalizedEmail, password).await().user
        } ?: throw DomainError.Unknown()
        userRepository.ensureProfile(
            uid = user.uid,
            email = normalizedEmail,
            fallbackDisplayName = normalizedEmail.substringBefore('@'),
        )
    }

    override suspend fun signUp(email: String, password: String, displayName: String) {
        val normalizedEmail = InputValidator.normalizeEmail(email)
        val user = firebaseCall {
            auth.createUserWithEmailAndPassword(normalizedEmail, password).await().user
        } ?: throw DomainError.Unknown()
        userRepository.createProfile(
            UserProfile(uid = user.uid, email = normalizedEmail, displayName = displayName.trim()),
        )
    }

    override fun signOut() = auth.signOut()
}
