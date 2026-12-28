package com.kinsync.android.pairing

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
import com.kinsync.android.network.ApiResult
import java.util.concurrent.TimeUnit

/**
 * Deletes this phone's profile at the backend after the elder withdrew consent (FR-7.3). Tries
 * until it succeeds, also after a restart: until then the old deadline could still cause an alert.
 */
class WithdrawalWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as KinSyncApplication).container.pairingRepository
        if (!repository.isWithdrawing.value) return Result.success()
        return when (repository.withdraw()) {
            is ApiResult.Success -> Result.success()
            is ApiResult.Failure -> Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "withdrawal"
        private const val BACKOFF_MINUTES = 1L

        /** Tries at once if there is a network; also starts over if a retry is already waiting. */
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WithdrawalWorker>()
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                    .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_MINUTES, TimeUnit.MINUTES)
                    .build(),
            )
        }
    }
}
