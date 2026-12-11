package com.roamly.app.ui.auth

import androidx.annotation.StringRes
import com.roamly.app.R
import com.roamly.app.model.AuthError
import com.roamly.app.model.AuthException

// Keep in sync with R.string.error_password_too_short.
internal const val MIN_PASSWORD_LENGTH = 8

private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

@StringRes
internal fun validateEmail(email: String): Int? = when {
    email.isEmpty() -> R.string.error_email_required
    !EMAIL_REGEX.matches(email) -> R.string.error_email_invalid
    else -> null
}

/** Validation for a new password and its confirmation (registration and password reset). */
internal fun validateNewPassword(password: String, confirmPassword: String): Pair<Int?, Int?> {
    val passwordError = when {
        password.isEmpty() -> R.string.error_password_required
        password.length < MIN_PASSWORD_LENGTH -> R.string.error_password_too_short
        else -> null
    }
    val confirmPasswordError = when {
        confirmPassword.isEmpty() -> R.string.error_confirm_password_required
        confirmPassword != password -> R.string.error_passwords_mismatch
        else -> null
    }
    return passwordError to confirmPasswordError
}

/** A user-facing message for a failed auth request; never the raw backend error. */
@StringRes
internal fun Throwable.authMessageRes(): Int = ((this as? AuthException)?.error ?: AuthError.Unknown).messageRes()

@StringRes
internal fun AuthError.messageRes(): Int = when (this) {
    AuthError.InvalidCredentials -> R.string.error_invalid_credentials
    AuthError.EmailNotConfirmed -> R.string.error_email_not_confirmed
    AuthError.UserAlreadyExists -> R.string.error_user_already_exists
    AuthError.WeakPassword -> R.string.error_weak_password
    AuthError.SamePassword -> R.string.error_same_password
    AuthError.InvalidEmail -> R.string.error_email_rejected
    AuthError.RateLimited -> R.string.error_rate_limited
    AuthError.SignupDisabled -> R.string.error_signup_disabled
    AuthError.RecoveryLinkInvalid -> R.string.error_recovery_link_invalid
    AuthError.RecoverySessionExpired -> R.string.error_recovery_session_expired
    AuthError.Network -> R.string.error_network
    AuthError.Unknown -> R.string.error_unknown
}
