package com.kinsync.android.schedule

import android.app.AlarmManager
import android.content.Context
import android.os.SystemClock
import com.kinsync.android.baseline.BaselineWorker
import com.kinsync.android.lastactive.LastActiveWorker
import com.kinsync.android.usage.AppUsageCollectionWorker
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * What KinSync does again and again while monitoring is on. Android may start a job up to [windowMillis] late to
 * save battery, and later still while the phone sleeps deeply.
 */
enum class RegularJob(
    /** An `AlarmManager` type; it decides what [nextRunMillis] counts from and whether the phone is woken. */
    val alarmType: Int,
    val windowMillis: Long,
    val nextRunMillis: () -> Long,
    val runNow: (Context) -> Unit,
    val cancel: (Context) -> Unit,
) {
    /** Does not wake the phone: while it sleeps, no app is used. */
    APP_USAGE(
        alarmType = AlarmManager.ELAPSED_REALTIME,
        windowMillis = TimeUnit.MINUTES.toMillis(10),
        nextRunMillis = { SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(15) },
        runNow = AppUsageCollectionWorker::runNow,
        cancel = AppUsageCollectionWorker::cancel,
    ),

    /** Once a night (FR-3.3). */
    USUAL_DAY(
        alarmType = AlarmManager.RTC_WAKEUP,
        windowMillis = TimeUnit.MINUTES.toMillis(30),
        nextRunMillis = {
            System.currentTimeMillis() + BaselineWorker.delayUntilNextRun(ZonedDateTime.now()).toMillis()
        },
        runNow = BaselineWorker::runNow,
        cancel = BaselineWorker::cancel,
    ),

    /** Wakes the phone, so that the family can tell a quiet person from a phone that is off (FR-9.1). */
    LAST_ACTIVE(
        alarmType = AlarmManager.ELAPSED_REALTIME_WAKEUP,
        windowMillis = TimeUnit.MINUTES.toMillis(10),
        nextRunMillis = { SystemClock.elapsedRealtime() + TimeUnit.HOURS.toMillis(1) },
        runNow = LastActiveWorker::syncNow,
        cancel = LastActiveWorker::cancel,
    ),
}
