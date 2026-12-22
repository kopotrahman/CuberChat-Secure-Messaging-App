package com.cuberchat.messenger.ui.profile

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.R
import com.cuberchat.messenger.data.user.ProfilePhotoEncoder
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.ProfileRepository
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

enum class ProfileField(val maxLength: Int) {
    Name(InputValidator.MAX_DISPLAY_NAME_LENGTH),
    About(InputValidator.MAX_ABOUT_LENGTH),
}

data class ProfileEditState(
    /** The field whose dialog is open, or null. */
    val editing: ProfileField? = null,
    val draft: String = "",
    val isSaving: Boolean = false,
    /** Shown in the dialog if one is open, otherwise under the photo. */
    @StringRes val error: Int? = null,
)

/** Edits the user's own photo, name and about text. */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: ProfileRepository,
    private val photos: ProfilePhotoEncoder,
) : ViewModel() {

    val profile: StateFlow<UserProfile?> = repository.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _edit = MutableStateFlow(ProfileEditState())
    val edit: StateFlow<ProfileEditState> = _edit.asStateFlow()

    fun startEditing(field: ProfileField, current: String) {
        if (!_edit.value.isSaving) _edit.value = ProfileEditState(editing = field, draft = current)
    }

    fun onDraftChange(value: String) = _edit.update { state ->
        val max = state.editing?.maxLength ?: return@update state
        if (value.length <= max) state.copy(draft = value, error = null) else state
    }

    fun cancelEditing() = _edit.update { if (it.isSaving) it else ProfileEditState() }

    fun saveDraft() {
        val state = _edit.value
        when (state.editing) {
            ProfileField.Name -> if (InputValidator.isValidDisplayName(state.draft)) {
                save { repository.updateName(state.draft) }
            } else {
                _edit.update { it.copy(error = R.string.error_display_name_blank) }
            }
            ProfileField.About -> save { repository.updateAbout(state.draft) }
            null -> Unit
        }
    }

    fun setPhoto(uri: Uri) = save { repository.updatePhoto(photos.encode(uri)) }

    fun removePhoto() = save { repository.updatePhoto(null) }

    private fun save(block: suspend () -> Unit) {
        if (_edit.value.isSaving) return
        _edit.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                block()
                _edit.value = ProfileEditState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _edit.update { it.copy(isSaving = false, error = e.toMessageRes()) }
            }
        }
    }
}
