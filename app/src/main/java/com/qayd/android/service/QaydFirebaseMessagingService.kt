package com.qayd.android.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.qayd.android.QaydApplication
import com.qayd.android.R
import com.qayd.android.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Receives high-priority data-only FCM pushes even when the app is closed or phone is in Doze.
 * PER USER DECISION: Does NOT include Allow/Deny action buttons directly inside the notification.
 * Tapping the notification opens the decision screen inside Qayd!
 */
class QaydFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        val app = applicationContext as? QaydApplication ?: return
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { app.partnerCloudManager.updateFcmTokenIfSignedIn(token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = data["type"].orEmpty()
        _pushEvents.tryEmit(type)
        val title = data["title"].orEmpty().ifBlank { "قَيد — تنبيه شريك الأمان" }
        val body = data["body"].orEmpty().ifBlank { "افتح التطبيق لمراجعة التفاصيل." }

        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PARTNER_REQUESTS,
                    "طلبات وموافقات شريك الأمان",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "إشعارات فورية لطلبات السماح والرفض وتنبيهات العبث"
                    enableVibration(true)
                }
            )
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_PARTNER_HUB, true)
            putExtra("extra_push_type", type)
            putExtra("extra_request_code", data["requestCode"].orEmpty())
        }
        val pi = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() and 0x7FFF).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_PARTNER_REQUESTS)
            .setSmallIcon(R.drawable.ic_shield_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        val notifId = when (type) {
            "approval_request" -> 3000 + (data["requestCode"].hashCode() and 0x0FFF)
            "tamper_alert", "recovery_used" -> 5000 + (System.currentTimeMillis().toInt() and 0x0FFF)
            else -> 2000 + (System.currentTimeMillis().toInt() and 0x0FFF)
        }
        nm.notify(notifId, notif)
    }

    companion object {
        const val CHANNEL_PARTNER_REQUESTS = "qayd_partner_requests"
        const val EXTRA_OPEN_PARTNER_HUB = "extra_open_partner_hub"
        private val _pushEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val pushEvents: SharedFlow<String> = _pushEvents.asSharedFlow()
    }
}
