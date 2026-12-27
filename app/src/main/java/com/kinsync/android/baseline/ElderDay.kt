package com.kinsync.android.baseline

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The elder's day runs from 03:00 to 03:00 local time, so using the phone after midnight does not
 * count as getting up (kinsync-docs ADR-0007).
 */
object ElderDay {
    const val START_HOUR = 3
    const val MINUTES_PER_DAY = 24 * 60

    private const val MINUTES_PER_HOUR = 60
    private const val START_MINUTE = START_HOUR * MINUTES_PER_HOUR

    /** The day that [epochMillis] belongs to; 02:59 still belongs to the day before. */
    fun dateOf(epochMillis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDateTime().minusHours(START_HOUR.toLong()).toLocalDate()

    fun startEpochMillis(date: LocalDate, zoneId: ZoneId): Long =
        date.atTime(START_HOUR, 0).atZone(zoneId).toInstant().toEpochMilli()

    /** Minutes on the clock since 03:00, from 0 to 1439. */
    fun minuteOfDay(epochMillis: Long, zoneId: ZoneId): Int {
        val time = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalTime()
        val minuteSinceMidnight = time.hour * MINUTES_PER_HOUR + time.minute
        return Math.floorMod(minuteSinceMidnight - START_MINUTE, MINUTES_PER_DAY)
    }

    /** The clock time that is [minuteOfDay] minutes after 03:00. */
    fun clockTime(minuteOfDay: Int): LocalTime = LocalTime.of(START_HOUR, 0).plusMinutes(minuteOfDay.toLong())
}
