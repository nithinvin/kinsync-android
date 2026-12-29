package com.kinsync.android.heartbeat

import android.content.Context

/** Reports real activity of the elder, and repeats it later if there is no connection. */
class ActivityReporter(private val appContext: Context, private val sender: HeartbeatSender) {

    suspend fun report(activityEpochMillis: Long): HeartbeatOutcome = repeatLater(sender.onActivity(activityEpochMillis))

    suspend fun reportVacationChange(tappedAtEpochMillis: Long): HeartbeatOutcome =
        repeatLater(sender.onVacationChange(tappedAtEpochMillis))

    private fun repeatLater(outcome: HeartbeatOutcome): HeartbeatOutcome {
        if (outcome == HeartbeatOutcome.RETRY_LATER) {
            HeartbeatWorker.enqueue(appContext)
        }
        return outcome
    }
}
