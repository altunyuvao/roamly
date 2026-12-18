package com.roamly.app.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.roamly.app.MainActivity
import com.roamly.app.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val CHANNEL_ID = "messages"

/**
 * Receives push messages. The server sends data-only messages (partner_id, partner_name, body) so this
 * service always builds the notification itself and tapping it opens that chat.
 */
@AndroidEntryPoint
class RoamlyMessagingService : FirebaseMessagingService() {

    @Inject lateinit var tokens: PushTokenRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A new token is only saved when someone is signed in; otherwise the call fails quietly and
    // register() runs again after the next sign-in.
    override fun onNewToken(token: String) {
        scope.launch { tokens.register(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val partnerId = data["partner_id"] ?: return
        val partnerName = data["partner_name"].orEmpty().ifBlank { getString(R.string.push_default_sender) }
        val body = data["body"].orEmpty()
        show(this, partnerId, partnerName, body)
    }

    companion object {
        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, context.getString(R.string.push_channel_name), NotificationManager.IMPORTANCE_HIGH),
                )
            }
        }

        fun show(context: Context, partnerId: String, partnerName: String, body: String) {
            ensureChannel(context)
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(PushNavigation.EXTRA_PARTNER_ID, partnerId)
                putExtra(PushNavigation.EXTRA_PARTNER_NAME, partnerName)
            }
            val pending = PendingIntent.getActivity(
                context,
                partnerId.hashCode(),
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(partnerName)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            // One notification per person: a new message from them replaces the previous one.
            NotificationManagerCompat.from(context).notify(partnerId.hashCode(), notification)
        }
    }
}
