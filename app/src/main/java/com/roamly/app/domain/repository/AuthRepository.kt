package com.roamly.app.domain.repository

import com.roamly.app.model.SessionState
import com.roamly.app.model.SignUpOutcome
import kotlinx.coroutines.flow.Flow

/** Failures are returned as [com.roamly.app.model.AuthException]. */
interface AuthRepository {
    val sessionState: Flow<SessionState>

    suspend fun signIn(email: String, password: String): Result<Unit>

    suspend fun signUp(email: String, password: String): Result<SignUpOutcome>

    /** Ends the session, including a password recovery session. */
    suspend fun signOut()

    /** Emails a password reset link that opens the app. */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>

    /**
     * Exchanges the one-time code from a password reset link for a recovery session.
     * On success [sessionState] becomes [SessionState.PasswordRecovery].
     */
    suspend fun startPasswordRecovery(code: String): Result<Unit>

    /** Permanently deletes the account and all its data (database function delete_my_account), then signs out. */
    suspend fun deleteAccount(): Result<Unit>

    /** Sets a new password for the user of the current (recovery) session. */
    suspend fun updatePassword(newPassword: String): Result<Unit>
}
