package com.cuberchat.messenger.data.push

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.cuberchat.messenger.di.ApplicationScope
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Handles the data-only "you have mail" ping. It never decrypts anything:
 * it shows the masked notification and acknowledges delivery.
 */
@AndroidEntryPoint
class CuberChatMessagingService : FirebaseMessagingService() {

    @Inject lateinit var auth: AuthRepository
    @Inject lateinit var vault: VaultManager
    @Inject lateinit var notifier: MessageNotifier
    @Inject lateinit var acknowledger: LockedDeliveryAcknowledger
    @Inject lateinit var tokens: PushTokenRegistrar
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data[KEY_TYPE] != TYPE_NEW_MESSAGE) return
        val uid = auth.currentUserIdOrNull() ?: return

        val session = vault.session.value
        val inForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        // While the real vault is open in the foreground, the sync engine shows it live.
        // While the decoy is open, a notification would hint that another vault exists.
        val suppress = session != null && (session.isDecoy || inForeground)
        if (!suppress) notifier.showNewMessage()

        scope.launch {
            runCatching { acknowledger.acknowledgePending(uid) }
                .onFailure { Timber.w("Acknowledge failed: %s", it.javaClass.simpleName) }
        }
    }

    override fun onNewToken(token: String) {
        val uid = auth.currentUserIdOrNull() ?: return
        scope.launch {
            runCatching { tokens.register(uid, token) }.onFailure { Timber.w("Token upload failed") }
        }
    }

    private companion object {
        const val KEY_TYPE = "type"
        const val TYPE_NEW_MESSAGE = "new_message"
    }
}
