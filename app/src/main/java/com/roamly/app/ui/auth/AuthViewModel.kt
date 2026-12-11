package com.roamly.app.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.R
import com.roamly.app.domain.repository.AuthRepository
import com.roamly.app.model.SignUpOutcome
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    @param:StringRes val confirmPasswordError: Int? = null,
    @param:StringRes val errorMessage: Int? = null,
    @param:StringRes val infoMessage: Int? = null,
    val isLoading: Boolean = false,
)

/**
 * Backs both the Login and Register screens. Navigation after a successful sign-in is
 * driven by the session state in [com.roamly.app.navigation.RoamlyNavHost], not by this ViewModel.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            infoMessage = R.string.reset_password_success.takeIf {
                savedStateHandle.get<Boolean>(RoamlyRoute.Login.ARG_PASSWORD_CHANGED) == true
            },
        ),
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) = _uiState.update {
        it.copy(email = value, emailError = null, errorMessage = null)
    }

    fun onPasswordChange(value: String) = _uiState.update {
        it.copy(password = value, passwordError = null, errorMessage = null)
    }

    fun onConfirmPasswordChange(value: String) = _uiState.update {
        it.copy(confirmPassword = value, confirmPasswordError = null, errorMessage = null)
    }

    fun signIn() {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val emailError = validateEmail(email)
        val passwordError = if (state.password.isEmpty()) R.string.error_password_required else null
        _uiState.update {
            it.copy(emailError = emailError, passwordError = passwordError, errorMessage = null, infoMessage = null)
        }
        if (emailError != null || passwordError != null) return

        submit {
            authRepository.signIn(email, state.password).map { null }
        }
    }

    fun signUp() {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val emailError = validateEmail(email)
        val (passwordError, confirmPasswordError) = validateNewPassword(state.password, state.confirmPassword)
        _uiState.update {
            it.copy(
                emailError = emailError,
                passwordError = passwordError,
                confirmPasswordError = confirmPasswordError,
                errorMessage = null,
                infoMessage = null,
            )
        }
        if (emailError != null || passwordError != null || confirmPasswordError != null) return

        submit {
            authRepository.signUp(email, state.password).map { outcome ->
                when (outcome) {
                    SignUpOutcome.SignedIn -> null
                    SignUpOutcome.ConfirmationRequired -> R.string.register_confirm_email
                }
            }
        }
    }

    /** Runs [request]; a successful result carries an optional info message to show. */
    private fun submit(request: suspend () -> Result<Int?>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            request().fold(
                onSuccess = { info ->
                    _uiState.update {
                        if (info == null) {
                            it.copy(isLoading = false)
                        } else {
                            it.copy(isLoading = false, infoMessage = info, password = "", confirmPassword = "")
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = error.authMessageRes()) }
                },
            )
        }
    }
}
