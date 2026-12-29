package com.kinsync.android.baseline

import com.kinsync.android.collector.UnlockEventDao
import com.kinsync.android.usage.AppUsageIntervalDao
import com.kinsync.android.vacation.VacationDao
import kotlinx.coroutines.flow.first
import java.time.Clock

/** Calculates the baseline from the recorded days and stores it (FR-3.1, FR-3.3). */
class BaselineUpdater(
    private val unlockEventDao: UnlockEventDao,
    private val appUsageIntervalDao: AppUsageIntervalDao,
    private val vacationDao: VacationDao,
    private val baselineDao: BaselineDao,
    /** Asked on every update, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    /**
     * A usual day that was learned once stays until a newer one is known. Without it no heartbeat
     * could be sent, so after two vacations in a row the elder would lose the protection unnoticed.
     */
    suspend fun update() {
        val now = clock()
        val zoneId = now.zone
        val today = ElderDay.dateOf(now.millis(), zoneId)
        val firstDay = today.minusDays(UsualDayCalculator.LOOK_BACK_DAYS.toLong())
        val from = ElderDay.startEpochMillis(firstDay, zoneId)
        val until = ElderDay.startEpochMillis(today, zoneId)

        vacationDao.deleteEndedBefore(firstDay)
        val usableDays = UsableDays.of(
            events = unlockEventDao.observeBetween(from, until).first(),
            appUsage = appUsageIntervalDao.observeOverlapping(from, until).first(),
            vacations = vacationDao.observeAll().first(),
            today = today,
            zoneId = zoneId,
        )
        val usualDay = UsualDayCalculator.calculate(usableDays)
        if (usualDay == null && baselineDao.observe().first()?.usualDay != null) return
        baselineDao.replace(
            Baseline(
                computedAtEpochMillis = now.millis(),
                usableDayCount = minOf(usableDays.size, UsualDayCalculator.MAX_DAYS),
                usualDay = usualDay,
            ),
        )
    }
}
