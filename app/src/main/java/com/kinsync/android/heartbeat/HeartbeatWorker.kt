package com.kinsync.android.heartbeat

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinsync.android.KinSyncApplication
import java.util.concurrent.TimeUnit

/** Repeats a heartbeat that could not be delivered, as soon as there is a network. */
class HeartbeatWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as KinSyncApplication).container
        return when (container.heartbeatSender.sendPending()) {
            HeartbeatOutcome.DONE -> Result.success()
            HeartbeatOutcome.RETRY_LATER -> Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "heartbeat_retry"
        private const val BACKOFF_MINUTES = 1L

        /** Starts over with short pauses if a retry is already waiting. */
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<HeartbeatWorker>()
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                    .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_MINUTES, TimeUnit.MINUTES)
                    .build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
