package com.cuberchat.messenger.ui.contacts

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.Contact
import com.cuberchat.messenger.domain.repository.ContactsRepository
import com.cuberchat.messenger.domain.validation.InputValidator
import com.cuberchat.messenger.ui.common.toMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddContactState(
    val isOpen: Boolean = false,
    val email: String = "",
    @StringRes val error: Int? = null,
    val isSubmitting: Boolean = false,
)

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val contactsRepository: ContactsRepository,
) : ViewModel() {

    val contacts: StateFlow<List<Contact>?> = contactsRepository.observeContacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _addContact = MutableStateFlow(AddContactState())
    val addContact: StateFlow<AddContactState> = _addContact.asStateFlow()

    fun openAddContact() = _addContact.update { AddContactState(isOpen = true) }

    fun dismissAddContact() = _addContact.update { if (it.isSubmitting) it else AddContactState() }

    fun onAddContactEmailChange(value: String) = _addContact.update { it.copy(email = value, error = null) }

    fun submitAddContact() {
        val current = _addContact.value
        if (current.isSubmitting) return
        if (!InputValidator.isValidEmail(current.email)) {
            _addContact.update { it.copy(error = R.string.error_email_invalid) }
            return
        }
        _addContact.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            try {
                contactsRepository.addContactByEmail(current.email)
                _addContact.value = AddContactState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _addContact.update { it.copy(isSubmitting = false, error = e.toMessageRes()) }
            }
        }
    }
}
