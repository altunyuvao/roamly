package com.roamly.app.push

import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

/**
 * Keeps this phone's push address (Firebase token) saved for the signed-in user, so the server knows where
 * to send message notifications. All failures are ignored: notifications are optional, the app works without.
 */
@Singleton
class PushTokenRepository @Inject constructor(
    private val postgrest: Postgrest,
) {
    /** Saves the current token for the signed-in user. Call after sign-in and whenever Firebase issues a new token. */
    suspend fun register(token: String? = null) {
        try {
            val t = token ?: currentToken() ?: return
            postgrest.rpc("register_device_token", tokenArgs(t))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Push is optional; try again next launch.
        }
    }

    /** Removes this phone's token, so a signed-out phone gets no notifications. Call before signing out. */
    suspend fun unregister() {
        try {
            val t = currentToken() ?: return
            postgrest.rpc("unregister_device_token", tokenArgs(t))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort.
        }
    }

    private suspend fun currentToken(): String? = try {
        suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
    } catch (e: IllegalStateException) {
        null // Firebase is not configured (no google-services.json in this build).
    }

    private fun tokenArgs(token: String) = buildJsonObject { put("p_token", token) }
}
