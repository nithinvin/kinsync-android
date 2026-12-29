package com.kinsync.android.baseline

import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventType
import com.kinsync.android.usage.AppUsageInterval
import com.kinsync.android.vacation.VacationPeriod
import com.kinsync.android.vacation.includes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What one complete day tells about the elder's routine. */
data class UsableDay(
    val date: LocalDate,
    /** Minutes after 03:00, see [ElderDay.minuteOfDay]. */
    val firstUnlockMinute: Int,
    val unlockCount: Int,
    /** Hours on the clock (0 to 23) with at least one unlock. */
    val activeHours: Set<Int>,
)

/** Picks the days that may be used to learn the usual day. */
object UsableDays {
    /**
     * Android keeps app usage even while KinSync is closed. On a normal day the first app is
     * opened within a minute of the first event, so an earlier start means that KinSync was not
     * recording and the first unlock of that day is not known.
     */
    private const val RECORDING_GAP_MILLIS = 5 * 60_000L

    /**
     * Returns the usable days before [today], oldest first. Today is left out because it is not
     * over yet. Vacation days, days without an unlock and days with a recording gap in the morning
     * are not usable.
     */
    fun of(
        events: List<UnlockEvent>,
        appUsage: List<AppUsageInterval>,
        vacations: List<VacationPeriod>,
        today: LocalDate,
        zoneId: ZoneId,
    ): List<UsableDay> {
        val firstAppStartByDate = appUsage
            .groupBy { ElderDay.dateOf(it.startEpochMillis, zoneId) }
            .mapValues { (_, intervals) -> intervals.minOf { it.startEpochMillis } }
        return events
            .groupBy { ElderDay.dateOf(it.timestampEpochMillis, zoneId) }
            .filterKeys { it < today && !vacations.includes(it) }
            .filter { (date, dayEvents) -> !hasRecordingGap(dayEvents, firstAppStartByDate[date]) }
            .mapNotNull { (date, dayEvents) -> usableDayOrNull(date, dayEvents, zoneId) }
            .sortedBy { it.date }
    }

    private fun hasRecordingGap(dayEvents: List<UnlockEvent>, firstAppStartEpochMillis: Long?): Boolean {
        if (firstAppStartEpochMillis == null) return false
        // Any event counts here, not only unlocks: an alarm or a call can show an app on the lock screen.
        val firstEventEpochMillis = dayEvents.minOf { it.timestampEpochMillis }
        return firstAppStartEpochMillis < firstEventEpochMillis - RECORDING_GAP_MILLIS
    }

    private fun usableDayOrNull(date: LocalDate, dayEvents: List<UnlockEvent>, zoneId: ZoneId): UsableDay? {
        val unlockTimes = dayEvents
            .filter { it.eventType == UnlockEventType.USER_PRESENT }
            .map { it.timestampEpochMillis }
        val firstUnlock = unlockTimes.minOrNull() ?: return null
        return UsableDay(
            date = date,
            firstUnlockMinute = ElderDay.minuteOfDay(firstUnlock, zoneId),
            unlockCount = unlockTimes.size,
            activeHours = unlockTimes.map { Instant.ofEpochMilli(it).atZone(zoneId).hour }.toSet(),
        )
    }
}
