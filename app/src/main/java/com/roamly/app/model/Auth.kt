package com.roamly.app.model

/**
 * Whether a user session exists. [Loading] until the stored session has been restored.
 * [PasswordRecovery] is a session opened from a password reset link: it may only be used to set a new password.
 */
enum class SessionState { Loading, SignedIn, SignedOut, PasswordRecovery }

enum class SignUpOutcome {
    /** The user is signed in straight away (email confirmation disabled). */
    SignedIn,

    /** The account exists but the user has to confirm their email before logging in. */
    ConfirmationRequired,
}

/** A password reset link the app was opened with. */
sealed interface PasswordRecoveryLink {
    data class Code(val code: String) : PasswordRecoveryLink {
        // Keep the one-time code out of logs and crash reports.
        override fun toString() = "Code(***)"
    }

    /** Supabase redirected with an error (e.g. expired link) or the link is malformed. */
    data object Invalid : PasswordRecoveryLink
}

/** Backend-agnostic auth failures the UI knows how to explain. */
enum class AuthError {
    InvalidCredentials,
    EmailNotConfirmed,
    UserAlreadyExists,
    WeakPassword,
    SamePassword,
    InvalidEmail,
    RateLimited,
    SignupDisabled,
    RecoveryLinkInvalid,
    RecoverySessionExpired,
    Network,
    Unknown,
}

class AuthException(val error: AuthError, cause: Throwable? = null) : Exception(error.name, cause)
