package com.kinsync.android.baseline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.permissions.UsageAccessPermission
import java.time.Duration
import java.time.ZonedDateTime

/**
 * Nightly job that learns the usual day again (FR-3.3). Does nothing unless the elder agreed to
 * the current consent text and finished onboarding (FR-7.1).
 */
class BaselineWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as KinSyncApplication).container
        if (container.consentManager.currentState().canCollect) {
            // The phone may have slept since the last collection, so the end of the day could be missing.
            if (UsageAccessPermission.isGranted(applicationContext)) {
                container.appUsageCollector.collect()
            }
            container.baselineUpdater.update()
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "baseline_now"

        /** The periodic job of earlier versions; a phone that is updated still has it. */
        private const val OLD_PERIODIC_WORK_NAME = "baseline_nightly"

        /** Half an hour after the elder's day ends. */
        private const val RUN_MINUTE = 30

        fun runNow(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(OLD_PERIODIC_WORK_NAME)
            workManager.enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<BaselineWorker>().build(),
            )
        }

        /** Stops the calculation (consent revoked). */
        fun cancel(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(OLD_PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(WORK_NAME)
        }

        /** Time from [now] until the next 03:30 on the clock. */
        internal fun delayUntilNextRun(now: ZonedDateTime): Duration {
            val runToday = now.toLocalDate().atTime(ElderDay.START_HOUR, RUN_MINUTE).atZone(now.zone)
            val nextRun = if (runToday.isAfter(now)) runToday else runToday.plusDays(1)
            return Duration.between(now, nextRun)
        }
    }
}
