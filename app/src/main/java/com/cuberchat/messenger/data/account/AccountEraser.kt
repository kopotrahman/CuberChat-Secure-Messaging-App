package com.cuberchat.messenger.data.account

import android.app.NotificationManager
import android.content.Context
import com.cuberchat.messenger.crypto.IdentityKeyProvider
import com.cuberchat.messenger.data.call.CallManager
import com.cuberchat.messenger.data.push.InboxChecker
import com.cuberchat.messenger.data.push.PushTokenRegistrar
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.BiometricVaultKey
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

/**
 * "Sign out & erase": removes every trace of the account from this device.
 * It behaves the same from the real and the decoy vault, so it cannot be used
 * to tell them apart; from the decoy it doubles as an emergency wipe.
 */
@Singleton
class AccountEraser @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val vault: VaultManager,
    private val biometric: BiometricVaultKey,
    private val identity: IdentityKeyProvider,
    private val pushTokens: PushTokenRegistrar,
    private val inbox: InboxChecker,
    private val calls: CallManager,
) {
    suspend fun eraseAndSignOut() {
        calls.hangUp()
        auth.currentUserIdOrNull()?.let { uid ->
            runCatching { pushTokens.unregister(uid) }.onFailure { Timber.w("Token removal failed") }
        }
        vault.erase()
        biometric.disable()
        inbox.clear()
        identity.destroy()
        context.getSystemService(NotificationManager::class.java)?.cancelAll()
        auth.signOut()
    }
}
