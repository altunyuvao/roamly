package com.roamly.app.navigation

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.R
import com.roamly.app.domain.repository.AuthRepository
import com.roamly.app.model.PasswordRecoveryLink
import com.roamly.app.model.SessionState
import com.roamly.app.ui.auth.authMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Progress of opening a password reset link. */
sealed interface RecoveryLinkState {
    data object Idle : RecoveryLinkState
    data object Verifying : RecoveryLinkState
    data class Failed(@param:StringRes val message: Int) : RecoveryLinkState
}

/**
 * App-wide session state that decides whether the user sees the auth flow, the password reset
 * screen or Home. Scoped to [com.roamly.app.MainActivity], which forwards password reset links here.
 */
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val pushTokens: com.roamly.app.push.PushTokenRepository,
) : ViewModel() {

    init {
        // Whenever someone is signed in, make sure this phone's push address is saved for them.
        viewModelScope.launch {
            authRepository.sessionState.collect { if (it == SessionState.SignedIn) pushTokens.register() }
        }
    }

    val sessionState: StateFlow<SessionState> = authRepository.sessionState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SessionState.Loading,
    )

    private val _recoveryLinkState = MutableStateFlow<RecoveryLinkState>(RecoveryLinkState.Idle)
    val recoveryLinkState: StateFlow<RecoveryLinkState> = _recoveryLinkState.asStateFlow()

    fun signOut() {
        viewModelScope.launch {
            pushTokens.unregister()
            authRepository.signOut()
        }
    }

    fun onPasswordRecoveryLink(link: PasswordRecoveryLink) {
        if (_recoveryLinkState.value == RecoveryLinkState.Verifying) return
        when (link) {
            PasswordRecoveryLink.Invalid ->
                _recoveryLinkState.value = RecoveryLinkState.Failed(R.string.error_recovery_link_invalid)
            is PasswordRecoveryLink.Code -> viewModelScope.launch {
                _recoveryLinkState.value = RecoveryLinkState.Verifying
                // On success the session state switches to PasswordRecovery, which opens ResetPasswordScreen.
                _recoveryLinkState.value = authRepository.startPasswordRecovery(link.code).fold(
                    onSuccess = { RecoveryLinkState.Idle },
                    onFailure = { RecoveryLinkState.Failed(it.authMessageRes()) },
                )
            }
        }
    }

    fun dismissRecoveryLinkError() {
        _recoveryLinkState.value = RecoveryLinkState.Idle
    }
}
