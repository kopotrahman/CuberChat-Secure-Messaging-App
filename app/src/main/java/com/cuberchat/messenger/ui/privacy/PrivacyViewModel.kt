package com.cuberchat.messenger.ui.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cuberchat.messenger.data.account.AccountEraser
import com.cuberchat.messenger.data.settings.VaultSettingsRepository
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.ProfileRepository
import com.cuberchat.messenger.vault.BiometricEnrollment
import com.cuberchat.messenger.vault.VaultManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.crypto.Cipher
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings that look and work the same in both vaults. Biometric enabling
 * silently fails in the decoy (see [BiometricEnrollment]).
 */
@HiltViewModel
class PrivacyViewModel @Inject constructor(
    private val vault: VaultManager,
    private val settings: VaultSettingsRepository,
    private val biometric: BiometricEnrollment,
    private val eraser: AccountEraser,
    profiles: ProfileRepository,
) : ViewModel() {

    val profile: StateFlow<UserProfile?> = profiles.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val biometricAvailable: Boolean = biometric.isAvailable()

    private val _biometricEnabled = MutableStateFlow(biometric.isEnabled())
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled.asStateFlow()

    private val _biometricFailed = MutableStateFlow(false)
    val biometricFailed: StateFlow<Boolean> = _biometricFailed.asStateFlow()

    val autoLockSeconds: StateFlow<Long?> = settings.observeAutoLockSeconds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val shareActiveStatus: StateFlow<Boolean> = settings.observeShareActiveStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setShareActiveStatus(share: Boolean) {
        viewModelScope.launch { settings.setShareActiveStatus(share) }
    }

    /** Another screen may have changed it meanwhile. */
    fun refreshBiometric() {
        _biometricEnabled.value = biometric.isEnabled()
    }

    fun prepareBiometricCipher(): Cipher? = runCatching { biometric.prepareCipher() }.getOrNull()

    fun onBiometricAuthenticated(cipher: Cipher) {
        viewModelScope.launch {
            val enabled = runCatching { biometric.enable(cipher) }.getOrDefault(false)
            _biometricEnabled.value = enabled
            _biometricFailed.value = !enabled
        }
    }

    fun disableBiometric() {
        biometric.disable()
        _biometricEnabled.value = false
        _biometricFailed.value = false
    }

    fun setAutoLock(seconds: Long) {
        viewModelScope.launch { settings.setAutoLockSeconds(seconds) }
    }

    fun lockNow() = vault.lock()

    fun eraseAndSignOut() {
        viewModelScope.launch { eraser.eraseAndSignOut() }
    }
}
