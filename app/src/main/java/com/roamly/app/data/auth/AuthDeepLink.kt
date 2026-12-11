package com.roamly.app.data.auth

import android.net.Uri
import com.roamly.app.model.PasswordRecoveryLink

/**
 * The deep link Supabase redirects to from password reset emails.
 * Must match the intent filter in AndroidManifest.xml and the Redirect URLs allow list in Supabase.
 */
object AuthDeepLink {
    const val SCHEME = "com.roamly.app"
    const val HOST = "auth-callback"
    const val REDIRECT_URL = "$SCHEME://$HOST"

    /** Returns null when [uri] is not an auth callback. Only password reset emails redirect here. */
    fun parsePasswordRecovery(uri: Uri): PasswordRecoveryLink? {
        if (uri.scheme != SCHEME || uri.host != HOST) return null
        // Supabase reports failures such as expired links as query or fragment parameters.
        val fragmentParams = uri.encodedFragment?.let { Uri.parse("?$it") }
        fun param(name: String) = uri.getQueryParameter(name) ?: fragmentParams?.getQueryParameter(name)

        if (param("error") != null || param("error_code") != null) return PasswordRecoveryLink.Invalid
        val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() } ?: return PasswordRecoveryLink.Invalid
        return PasswordRecoveryLink.Code(code)
    }
}
