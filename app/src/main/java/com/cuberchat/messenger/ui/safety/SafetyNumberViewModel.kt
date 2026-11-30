package com.cuberchat.messenger.ui.safety

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.crypto.CryptoService
import com.cuberchat.messenger.crypto.SafetyNumber
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.ContactsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Base64
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SafetyNumberViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val contacts: ContactsRepository,
    crypto: CryptoService,
    auth: AuthRepository,
) : ViewModel() {

    // Key matches SafetyNumberRoute.peerId.
    private val peerId: String = checkNotNull(savedStateHandle["peerId"])

    val contact: StateFlow<Contact?> = contacts.observeContact(peerId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 12 blocks of 5 digits, or null while the contact's key is unknown. */
    val safetyNumber: StateFlow<List<String>?> = contacts.observePublicKey(peerId)
        .map { peerKey ->
            val selfId = auth.currentUserIdOrNull() ?: return@map null
            peerKey?.let { SafetyNumber.compute(selfId, crypto.ownPublicKey(), peerId, Base64.getDecoder().decode(it)) }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { runCatching { contacts.refreshKey(peerId) } }
    }

    fun setVerified(verified: Boolean) {
        viewModelScope.launch { contacts.setVerified(peerId, verified) }
    }
}
