package com.kinsync.android.alerts

import android.content.Context
import android.util.Log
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

/**
 * Sends the push address to the backend and tries until it succeeds. It runs every time KinSync is
 * opened, so an address that the backend has lost is replaced without any extra bookkeeping.
 */
class PushTokenWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!FirebasePushToken.isConfigured(applicationContext)) {
            Log.w(TAG, "Built without google-services.json: this phone gets no pushes")
            return Result.failure()
        }
        val container = (applicationContext as KinSyncApplication).container
        return when (container.pushTokenSender.send()) {
            PushTokenOutcome.DONE -> Result.success()
            PushTokenOutcome.RETRY_LATER -> Result.retry()
        }
    }

    companion object {
        private const val TAG = "PushTokenWorker"
        private const val WORK_NAME = "push_token"
        private const val BACKOFF_MINUTES = 1L

        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<PushTokenWorker>()
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                    .build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
