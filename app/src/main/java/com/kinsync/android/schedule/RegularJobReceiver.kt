package com.kinsync.android.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.heartbeat.HeartbeatWorker

/**
 * Starts every [RegularJob] when it is due; each alarm sets the next one.
 *
 * Periodic WorkManager jobs are not used: after each run WorkManager cancels the finished job by its id,
 * which also removes the next run if another job was added at that moment. The job then stays away
 * until Android starts KinSync again, which can take days.
 */
class RegularJobReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val job = RegularJob.entries.firstOrNull { it.name == intent.action } ?: return
        val container = (context.applicationContext as KinSyncApplication).container
        if (!container.consentManager.currentState().canCollect) return
        start(context, job)
        // A repeat can get lost in the same way. It only repeats real activity and never makes up any (ADR-0007).
        if (container.heartbeatStore.state.value.pendingActivityEpochMillis != null) {
            HeartbeatWorker.enqueue(context)
        }
    }

    companion object {
        /** Runs every job now and then regularly. Starting again is harmless. */
        fun startAll(context: Context) = RegularJob.entries.forEach { start(context, it) }

        /** Stops every job (consent revoked). */
        fun stopAll(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            RegularJob.entries.forEach { job ->
                alarmManager.cancel(pendingIntent(context, job))
                job.cancel(context)
            }
        }

        private fun start(context: Context, job: RegularJob) {
            job.runNow(context)
            context.getSystemService(AlarmManager::class.java).setWindow(
                job.alarmType,
                job.nextRunMillis(),
                job.windowMillis,
                pendingIntent(context, job),
            )
        }

        /** The action tells the alarms apart; without it each one would replace the one before. */
        internal fun pendingIntent(context: Context, job: RegularJob): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, RegularJobReceiver::class.java).setAction(job.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
