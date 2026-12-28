package com.kinsync.android.heartbeat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.kinsync.android.R
import java.time.Duration

/**
 * The question as a notification. Unlocking the phone answers it. On an unlocked phone a tap anywhere
 * on it does too; on a phone locked with a PIN Android lets only the button through.
 */
class SystemNudgeNotifier(private val appContext: Context) : NudgeNotifier {
    private val manager = appContext.getSystemService(NotificationManager::class.java)

    override fun show(phase: NudgePhase) {
        // Two ids, so that the second message makes a sound again and a repeated call does not.
        if (phase != NudgePhase.ASKING) manager.cancel(ASKING_ID)
        if (phase != NudgePhase.MISSED) manager.cancel(MISSED_ID)
        when (phase) {
            NudgePhase.NONE -> Unit
            NudgePhase.ASKING -> post(ASKING_ID, question(R.string.nudge_title, R.string.nudge_body))
            NudgePhase.MISSED -> post(MISSED_ID, question(R.string.nudge_missed_title, R.string.nudge_missed_body))
        }
    }

    /** Confirms the elder's answer; disappears by itself. */
    fun showThanks(isDelivered: Boolean) {
        val body = if (isDelivered) R.string.nudge_thanks_body else R.string.nudge_thanks_not_sent
        post(
            THANKS_ID,
            message(R.string.nudge_thanks_title, body)
                .setSilent(true)
                .setTimeoutAfter(THANKS_DURATION.toMillis())
                .build(),
        )
    }

    private fun question(@StringRes title: Int, @StringRes body: Int): Notification {
        val confirm = NudgeReceiver.confirmIntent(appContext)
        return message(title, body)
            .setContentIntent(confirm)
            .addAction(0, appContext.getString(R.string.nudge_confirm), confirm)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun message(@StringRes title: Int, @StringRes body: Int): NotificationCompat.Builder {
        val text = appContext.getString(body)
        return NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setContentTitle(appContext.getString(title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Readable without unlocking, because it must be answered quickly.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    }

    private fun post(id: Int, notification: Notification) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.nudge_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        )
        manager.createNotificationChannel(channel)
        manager.notify(id, notification)
    }

    private companion object {
        const val CHANNEL_ID = "kinsync_nudge"
        const val ASKING_ID = 1002
        const val MISSED_ID = 1003
        const val THANKS_ID = 1004
        val THANKS_DURATION: Duration = Duration.ofMinutes(1)
    }
}
