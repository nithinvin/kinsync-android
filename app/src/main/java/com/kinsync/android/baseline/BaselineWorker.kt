package com.kinsync.android.baseline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinsync.android.KinSyncApplication
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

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
            container.baselineUpdater.update()
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "baseline_nightly"
        private const val IMMEDIATE_WORK_NAME = "baseline_now"
        private const val PERIOD_HOURS = 24L

        /** Half an hour after the elder's day ends, so its last app usage has been collected. */
        private const val RUN_MINUTE = 30

        /**
         * Calculates once now and then every night. Safe to call repeatedly: the nightly job is
         * kept if it already exists.
         */
        fun schedule(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BaselineWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                    .setInitialDelay(delayUntilNextRun(ZonedDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
                    .build(),
            )
            workManager.enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<BaselineWorker>().build(),
            )
        }

        /** Stops the calculation (consent revoked). */
        fun cancel(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        }

        /** Time from [now] until the next 03:30 on the clock. */
        internal fun delayUntilNextRun(now: ZonedDateTime): Duration {
            val runToday = now.toLocalDate().atTime(ElderDay.START_HOUR, RUN_MINUTE).atZone(now.zone)
            val nextRun = if (runToday.isAfter(now)) runToday else runToday.plusDays(1)
            return Duration.between(now, nextRun)
        }
    }
}
