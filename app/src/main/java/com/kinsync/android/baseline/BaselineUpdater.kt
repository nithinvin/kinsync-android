package com.kinsync.android.baseline

import com.kinsync.android.collector.UnlockEventDao
import com.kinsync.android.usage.AppUsageIntervalDao
import kotlinx.coroutines.flow.first
import java.time.Clock

/** Calculates the baseline from the recorded days and stores it (FR-3.1, FR-3.3). */
class BaselineUpdater(
    private val unlockEventDao: UnlockEventDao,
    private val appUsageIntervalDao: AppUsageIntervalDao,
    private val baselineDao: BaselineDao,
    /** Asked on every update, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    suspend fun update() {
        val now = clock()
        val zoneId = now.zone
        val today = ElderDay.dateOf(now.millis(), zoneId)
        val from = ElderDay.startEpochMillis(today.minusDays(UsualDayCalculator.LOOK_BACK_DAYS.toLong()), zoneId)
        val until = ElderDay.startEpochMillis(today, zoneId)

        val usableDays = UsableDays.of(
            events = unlockEventDao.observeBetween(from, until).first(),
            appUsage = appUsageIntervalDao.observeOverlapping(from, until).first(),
            today = today,
            zoneId = zoneId,
        )
        baselineDao.replace(
            Baseline(
                computedAtEpochMillis = now.millis(),
                usableDayCount = minOf(usableDays.size, UsualDayCalculator.MAX_DAYS),
                usualDay = UsualDayCalculator.calculate(usableDays),
            ),
        )
    }
}
