package com.cuberchat.messenger.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.domain.model.ConversationSummary
import com.cuberchat.messenger.domain.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class ChatsViewModel @Inject constructor(chats: ChatRepository) : ViewModel() {
    /** Null until the first database emission, to tell "loading" from "empty". */
    val conversations: StateFlow<List<ConversationSummary>?> = chats.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
