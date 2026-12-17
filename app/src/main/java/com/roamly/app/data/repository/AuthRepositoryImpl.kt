package com.roamly.app.data.repository

import android.content.Context
import androidx.core.content.edit
import com.roamly.app.data.auth.AuthDeepLink
import com.roamly.app.domain.repository.AuthRepository
import com.roamly.app.model.AuthError
import com.roamly.app.model.AuthException
import com.roamly.app.model.SessionState
import com.roamly.app.model.SignUpOutcome
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.AuthSessionMissingException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionSource
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val PREFS_NAME = "roamly_auth"
private const val KEY_PASSWORD_RECOVERY = "password_recovery_pending"
// Which email was requested last ("signup" or "recovery"): both links open the app the same way,
// and only the last request's code verifier can be exchanged, so the last request decides.
private const val KEY_LAST_LINK = "last_link_kind"

class AuthRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: io.github.jan.supabase.postgrest.Postgrest,
    @ApplicationContext context: Context,
) : AuthRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Persisted so a recovery session never unlocks Home, even if the app is killed before
    // the new password is saved. Only a flag is stored here; the session itself is kept by supabase-kt.
    private val passwordRecovery = MutableStateFlow(prefs.getBoolean(KEY_PASSWORD_RECOVERY, false))

    override val sessionState: Flow<SessionState> = combine(auth.sessionStatus, passwordRecovery) { status, recovery ->
        when (status) {
            SessionStatus.Initializing -> SessionState.Loading
            // The stored session is kept and refreshed again later (e.g. when back online).
            is SessionStatus.Authenticated, is SessionStatus.RefreshFailure ->
                if (recovery) SessionState.PasswordRecovery else SessionState.SignedIn
            is SessionStatus.NotAuthenticated -> SessionState.SignedOut
        }
    }.distinctUntilChanged()

    override suspend fun signIn(email: String, password: String): Result<Unit> = runAuthCatching {
        setPasswordRecovery(false)
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    override suspend fun signUp(email: String, password: String): Result<SignUpOutcome> = runAuthCatching {
        setPasswordRecovery(false)
        prefs.edit { putString(KEY_LAST_LINK, "signup") }
        auth.signUpWith(Email, redirectUrl = AuthDeepLink.REDIRECT_URL) {
            this.email = email
            this.password = password
        }
        // With email confirmation enabled Supabase creates the user but no session.
        if (auth.currentSessionOrNull() != null) SignUpOutcome.SignedIn else SignUpOutcome.ConfirmationRequired
    }

    override suspend fun signOut() {
        try {
            auth.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The server call failed (e.g. offline); still drop the local session.
            auth.clearSession()
        }
        // Cleared only after the session is gone, so a recovery session never shows up as signed in.
        setPasswordRecovery(false)
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = runAuthCatching {
        prefs.edit { putString(KEY_LAST_LINK, "recovery") }
        auth.resetPasswordForEmail(email, redirectUrl = AuthDeepLink.REDIRECT_URL)
    }

    override suspend fun startPasswordRecovery(code: String): Result<Unit> = runAuthCatching(Exception::toRecoveryLinkError) {
        // Don't race the restore of a stored session, which would overwrite the recovery session.
        auth.sessionStatus.first { it !is SessionStatus.Initializing }
        // Uses the PKCE code verifier stored on this device when the reset email was requested.
        if (prefs.getString(KEY_LAST_LINK, null) == "signup") {
            // Email confirmation link: a normal sign-in, no password change needed.
            auth.exchangeCodeForSession(code)
            prefs.edit { remove(KEY_LAST_LINK) }
            return@runAuthCatching
        }
        val session = auth.exchangeCodeForSession(code, saveSession = false)
        // Flag first, so the new session is never treated as a normal sign-in.
        setPasswordRecovery(true)
        try {
            auth.importSession(session, source = SessionSource.External)
        } catch (e: Exception) {
            auth.clearSession()
            setPasswordRecovery(false)
            throw e
        }
    }

    override suspend fun deleteAccount(): Result<Unit> = runAuthCatching {
        postgrest.rpc("delete_my_account")
        signOut()
    }

    override suspend fun updatePassword(newPassword: String): Result<Unit> = runAuthCatching {
        auth.updateUser { password = newPassword }
    }

    private fun setPasswordRecovery(value: Boolean) {
        if (passwordRecovery.value == value) return
        prefs.edit { putBoolean(KEY_PASSWORD_RECOVERY, value) }
        passwordRecovery.value = value
    }

    private inline fun <T> runAuthCatching(
        toAuthError: (Exception) -> AuthError = Exception::toAuthError,
        block: () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(AuthException(toAuthError(e), e))
    }
}

private fun Exception.toAuthError(): AuthError = when (this) {
    is AuthSessionMissingException -> AuthError.RecoverySessionExpired
    is AuthRestException -> when (errorCode) {
        AuthErrorCode.InvalidCredentials -> AuthError.InvalidCredentials
        AuthErrorCode.EmailNotConfirmed -> AuthError.EmailNotConfirmed
        AuthErrorCode.UserAlreadyExists, AuthErrorCode.EmailExists -> AuthError.UserAlreadyExists
        AuthErrorCode.WeakPassword -> AuthError.WeakPassword
        AuthErrorCode.SamePassword -> AuthError.SamePassword
        AuthErrorCode.EmailAddressInvalid, AuthErrorCode.ValidationFailed -> AuthError.InvalidEmail
        AuthErrorCode.OverRequestRateLimit, AuthErrorCode.OverEmailSendRateLimit -> AuthError.RateLimited
        AuthErrorCode.SignupDisabled, AuthErrorCode.EmailProviderDisabled -> AuthError.SignupDisabled
        // Only reachable while updating the password with a recovery session.
        AuthErrorCode.SessionNotFound,
        AuthErrorCode.SessionExpired,
        AuthErrorCode.RefreshTokenNotFound,
        AuthErrorCode.ReauthenticationNeeded -> AuthError.RecoverySessionExpired
        else -> AuthError.Unknown
    }
    // Covers supabase-kt's HttpRequestException and Ktor timeouts.
    is IOException -> AuthError.Network
    else -> AuthError.Unknown
}

private fun Exception.toRecoveryLinkError(): AuthError = when (this) {
    is IOException -> AuthError.Network
    is AuthRestException -> when (errorCode) {
        AuthErrorCode.OverRequestRateLimit -> AuthError.RateLimited
        // flow_state_expired, flow_state_not_found, bad_code_verifier, ...: expired, used or replaced link.
        else -> AuthError.RecoveryLinkInvalid
    }
    // supabase-kt throws this when no code verifier is stored: the link was already used,
    // or opened on a different device / app install than the one that requested it.
    is IllegalArgumentException -> AuthError.RecoveryLinkInvalid
    else -> AuthError.Unknown
}
