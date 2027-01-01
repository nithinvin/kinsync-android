package com.kinsync.android.usage

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.permissions.UsageAccessPermission

/**
 * Background job that collects app usage. Does nothing unless the elder agreed to the current
 * consent text, finished onboarding and granted usage access (FR-7.1, FR-2.2).
 */
class AppUsageCollectionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as KinSyncApplication).container
        val mayCollect = container.consentManager.currentState().canCollect &&
            UsageAccessPermission.isGranted(applicationContext)
        if (mayCollect) {
            container.appUsageCollector.collect()
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "app_usage_collection_now"

        /** The periodic job of earlier versions; a phone that is updated still has it. */
        private const val OLD_PERIODIC_WORK_NAME = "app_usage_collection_periodic"

        fun runNow(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(OLD_PERIODIC_WORK_NAME)
            workManager.enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<AppUsageCollectionWorker>().build(),
            )
        }

        /** Stops the app-usage collection (consent revoked). */
        fun cancel(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(OLD_PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }
}
