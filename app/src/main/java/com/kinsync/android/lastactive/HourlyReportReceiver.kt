package com.kinsync.android.lastactive

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.kinsync.android.KinSyncApplication
import java.util.concurrent.TimeUnit

/**
 * Starts the hourly report of the last active time (FR-9.1).
 *
 * Each alarm sets the next one. A periodic WorkManager job is not used: its next run can get lost when
 * another job is added at the moment it finishes, and the family would then see an old time for hours.
 */
class HourlyReportReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as KinSyncApplication).container
        if (!container.consentManager.currentState().canCollect) return
        start(context)
    }

    companion object {
        private val PERIOD_MILLIS = TimeUnit.HOURS.toMillis(1)

        /**
         * Reports now and then about every hour. Starting again is harmless. The alarm is not exact and
         * waits while the phone sleeps deeply, to save battery.
         */
        fun start(context: Context) {
            LastActiveWorker.syncNow(context)
            context.getSystemService(AlarmManager::class.java).set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + PERIOD_MILLIS,
                pendingIntent(context),
            )
        }

        fun stop(context: Context) {
            context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
            LastActiveWorker.cancel(context)
        }

        private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, HourlyReportReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
