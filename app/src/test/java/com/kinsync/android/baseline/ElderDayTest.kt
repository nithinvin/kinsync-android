package com.kinsync.android.baseline

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ElderDayTest {

    private val india = ZoneId.of("Asia/Kolkata")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun millis(text: String, zoneId: ZoneId = india) =
        ZonedDateTime.of(java.time.LocalDateTime.parse(text), zoneId).toInstant().toEpochMilli()

    @Test
    fun dayChangesAtThreeInTheMorning() {
        assertEquals(LocalDate.of(2026, 12, 9), ElderDay.dateOf(millis("2026-12-10T02:59:59"), india))
        assertEquals(LocalDate.of(2026, 12, 10), ElderDay.dateOf(millis("2026-12-10T03:00:00"), india))
        assertEquals(millis("2026-12-10T03:00:00"), ElderDay.startEpochMillis(LocalDate.of(2026, 12, 10), india))
    }

    @Test
    fun minutesCountFromThree() {
        assertEquals(0, ElderDay.minuteOfDay(millis("2026-12-10T03:00:59"), india))
        assertEquals(240, ElderDay.minuteOfDay(millis("2026-12-10T07:00:00"), india))
        assertEquals(1439, ElderDay.minuteOfDay(millis("2026-12-11T02:59:00"), india))
    }

    @Test
    fun clockTimeIsTheReverse() {
        assertEquals(LocalTime.of(7, 0), ElderDay.clockTime(240))
        assertEquals(LocalTime.of(3, 0), ElderDay.clockTime(ElderDay.MINUTES_PER_DAY))
    }

    @Test
    fun changeToSummerTime_keepsTheClockTime() {
        // In Berlin the clock jumps from 02:00 to 03:00 on 29 March 2026.
        val sevenOnTheClock = millis("2026-03-29T07:00:00", berlin)

        assertEquals(LocalDate.of(2026, 3, 29), ElderDay.dateOf(sevenOnTheClock, berlin))
        assertEquals(240, ElderDay.minuteOfDay(sevenOnTheClock, berlin))
        assertEquals(LocalDate.of(2026, 3, 28), ElderDay.dateOf(millis("2026-03-29T01:59:00", berlin), berlin))
    }
}
