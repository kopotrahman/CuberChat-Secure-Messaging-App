package com.cuberchat.messenger.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Which top-level screen the app shows. The real/decoy distinction is deliberately absent. */
sealed interface RootState {
    data object SignedOut : RootState
    data object NeedsPinSetup : RootState
    data object Locked : RootState
    /** [generation] changes on every unlock so the navigation stack is rebuilt. */
    data class Unlocked(val generation: Int) : RootState
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    vault: VaultManager,
    auth: AuthRepository,
) : ViewModel() {

    val state: StateFlow<RootState> = combine(vault.isSetUp, vault.session, auth.currentUserId) { isSetUp, session, uid ->
        when {
            session != null -> RootState.Unlocked(System.identityHashCode(session))
            isSetUp -> RootState.Locked
            uid == null -> RootState.SignedOut
            else -> RootState.NeedsPinSetup
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        when {
            vault.isSetUp.value -> RootState.Locked
            auth.currentUserIdOrNull() == null -> RootState.SignedOut
            else -> RootState.NeedsPinSetup
        },
    )
}
