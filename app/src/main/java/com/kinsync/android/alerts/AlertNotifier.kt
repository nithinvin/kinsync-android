package com.kinsync.android.alerts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.kinsync.android.MainActivity
import com.kinsync.android.R

/**
 * Notifications about alerts. While KinSync is not on screen, Google Play services shows them; this
 * class then only supplies the channel. Both use the alert id as tag and the id 0, so that an alert
 * never has two notifications (api-contract.md §5).
 */
class AlertNotifier(private val appContext: Context) {
    private val manager = appContext.getSystemService(NotificationManager::class.java)

    /** Must run before the first push arrives; calling it again changes nothing. */
    fun createChannel() {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                appContext.getString(R.string.alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }

    /** False if the caregiver switched off notifications for KinSync or for alerts. */
    fun canNotify(): Boolean {
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        val isChannelOff = channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled() && !isChannelOff
    }

    fun show(alertId: String, title: String, body: String) {
        createChannel()
        val openApp = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        manager.notify(alertId, NOTIFICATION_ID, notification)
    }

    /** Removes the notifications of alerts that somebody has resolved. */
    fun cancel(alertIds: Collection<String>) {
        alertIds.forEach { manager.cancel(it, NOTIFICATION_ID) }
    }

    companion object {
        /** Agreed with the backend, which names it in every push. */
        const val CHANNEL_ID = "family_alerts"
        private const val NOTIFICATION_ID = 0
    }
}
