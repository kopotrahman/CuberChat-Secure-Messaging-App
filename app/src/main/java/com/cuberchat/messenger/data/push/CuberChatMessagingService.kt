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
 * Handles the data-only pings sent by the push relay. It never decrypts
 * anything: it shows a masked notification and, for messages, acknowledges
 * delivery from routing metadata alone.
 */
@AndroidEntryPoint
class CuberChatMessagingService : FirebaseMessagingService() {

    @Inject lateinit var auth: AuthRepository
    @Inject lateinit var vault: VaultManager
    @Inject lateinit var inbox: InboxChecker
    @Inject lateinit var callNotifier: CallNotifier
    @Inject lateinit var tokens: PushTokenRegistrar
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onMessageReceived(message: RemoteMessage) {
        if (auth.currentUserIdOrNull() == null) return
        val inForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        when (message.data[KEY_TYPE]) {
            TYPE_NEW_MESSAGE -> scope.launch {
                runCatching { inbox.check(pushed = true, appInForeground = inForeground) }
                    .onFailure { Timber.w("Inbox check failed: %s", it.javaClass.simpleName) }
            }
            // Only while locked: ring, and let the user unlock to see who is calling.
            // With the real vault open, IncomingCallWatcher already rings (and notifies
            // if backgrounded). With the decoy open, a call notification would hint that
            // another vault exists.
            TYPE_INCOMING_CALL -> if (vault.session.value == null) callNotifier.showIncoming()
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
        const val TYPE_INCOMING_CALL = "incoming_call"
    }
}
