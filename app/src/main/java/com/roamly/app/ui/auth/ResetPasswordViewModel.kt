package com.roamly.app.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ResetPasswordUiState(
    val password: String = "",
    val confirmPassword: String = "",
    @param:StringRes val passwordError: Int? = null,
    @param:StringRes val confirmPasswordError: Int? = null,
    @param:StringRes val errorMessage: Int? = null,
    val isLoading: Boolean = false,
    /** Set once the new password is saved; the screen then leaves the recovery flow. */
    val passwordChanged: Boolean = false,
)

/**
 * Sets a new password with the recovery session. Signing out of that session afterwards is done by
 * [com.roamly.app.navigation.RoamlyNavHost] together with the navigation to Login.
 */
@HiltViewModel
class ResetPasswordViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ResetPasswordUiState())
    val uiState: StateFlow<ResetPasswordUiState> = _uiState.asStateFlow()

    fun onPasswordChange(value: String) = _uiState.update {
        it.copy(password = value, passwordError = null, errorMessage = null)
    }

    fun onConfirmPasswordChange(value: String) = _uiState.update {
        it.copy(confirmPassword = value, confirmPasswordError = null, errorMessage = null)
    }

    fun savePassword() {
        val state = _uiState.value
        if (state.isLoading || state.passwordChanged) return
        val (passwordError, confirmPasswordError) = validateNewPassword(state.password, state.confirmPassword)
        _uiState.update {
            it.copy(passwordError = passwordError, confirmPasswordError = confirmPasswordError, errorMessage = null)
        }
        if (passwordError != null || confirmPasswordError != null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            authRepository.updatePassword(state.password).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(isLoading = false, passwordChanged = true, password = "", confirmPassword = "")
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = error.authMessageRes()) }
                },
            )
        }
    }
}
