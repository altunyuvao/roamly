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

data class ForgotPasswordUiState(
    val email: String = "",
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val errorMessage: Int? = null,
    val isLoading: Boolean = false,
    val emailSent: Boolean = false,
)

@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ForgotPasswordUiState())
    val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) = _uiState.update {
        it.copy(email = value, emailError = null, errorMessage = null, emailSent = false)
    }

    fun sendResetLink() {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val emailError = validateEmail(email)
        _uiState.update { it.copy(emailError = emailError, errorMessage = null, emailSent = false) }
        if (emailError != null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            authRepository.sendPasswordResetEmail(email).fold(
                // Supabase answers the same whether or not the account exists, so the
                // confirmation never reveals which emails are registered.
                onSuccess = { _uiState.update { it.copy(isLoading = false, emailSent = true) } },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = error.authMessageRes()) }
                },
            )
        }
    }
}
