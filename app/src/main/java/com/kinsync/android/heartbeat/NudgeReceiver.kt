package com.kinsync.android.heartbeat

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kinsync.android.AppContainer
import com.kinsync.android.KinSyncApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Receives the alarm of [SystemNudgeAlarm] and the elder's answer. Not reachable for other apps. */
class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as KinSyncApplication).container
        when (intent.action) {
            ACTION_CHECK -> runAsync { container.nudge.update() }
            ACTION_CONFIRM -> {
                val answeredAt = System.currentTimeMillis()
                runAsync { confirm(context.applicationContext, container, answeredAt) }
            }
        }
    }

    private suspend fun confirm(appContext: Context, container: AppContainer, answeredAt: Long) {
        if (!container.consentManager.currentState().canCollect) return
        val report = CoroutineScope(Dispatchers.IO).async { container.activityReporter.report(answeredAt) }
        val outcome = withTimeoutOrNull(MAX_WAIT_MILLIS) { report.await() }
        if (outcome == null) {
            // Android stops slow receivers. The answer is stored, so the worker can take over.
            HeartbeatWorker.enqueue(appContext)
        }
        container.nudge.update()
        SystemNudgeNotifier(appContext).showThanks(isDelivered = outcome == HeartbeatOutcome.DONE)
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                block()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_CHECK = "com.kinsync.android.action.CHECK_NUDGE"
        private const val ACTION_CONFIRM = "com.kinsync.android.action.CONFIRM_OK"
        private const val MAX_WAIT_MILLIS = 7_000L

        fun checkIntent(context: Context): PendingIntent = pendingIntent(context, ACTION_CHECK)

        fun confirmIntent(context: Context): PendingIntent = pendingIntent(context, ACTION_CONFIRM)

        private fun pendingIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NudgeReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
