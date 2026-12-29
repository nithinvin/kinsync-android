package com.kinsync.android.baseline

import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventType
import com.kinsync.android.usage.AppUsageInterval
import com.kinsync.android.vacation.VacationPeriod
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class UsableDaysTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 10)

    private fun millis(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun event(text: String, type: UnlockEventType = UnlockEventType.USER_PRESENT) =
        UnlockEvent(eventType = type, timestampEpochMillis = millis(text))

    private fun app(start: String) = AppUsageInterval(
        packageName = "com.example.maps",
        startEpochMillis = millis(start),
        endEpochMillis = millis(start) + 60_000L,
    )

    private fun usableDays(
        events: List<UnlockEvent>,
        appUsage: List<AppUsageInterval> = emptyList(),
        vacations: List<VacationPeriod> = emptyList(),
    ) = UsableDays.of(events, appUsage, vacations, today, zone)

    @Test
    fun normalDay_hasFirstUnlockCountAndHours() {
        val days = usableDays(
            events = listOf(
                event("2026-12-09T09:15"),
                event("2026-12-09T07:00"),
                event("2026-12-09T09:45"),
                event("2026-12-10T01:30"),
            ),
            appUsage = listOf(app("2026-12-09T07:00")),
        )

        val expected = UsableDay(
            date = LocalDate.of(2026, 12, 9),
            firstUnlockMinute = 240,
            unlockCount = 4,
            activeHours = setOf(7, 9, 1),
        )
        assertEquals(listOf(expected), days)
    }

    @Test
    fun today_isLeftOut() {
        assertEquals(emptyList<UsableDay>(), usableDays(listOf(event("2026-12-10T07:00"))))
    }

    @Test
    fun noData_givesNoDays() {
        assertEquals(emptyList<UsableDay>(), usableDays(emptyList()))
    }

    @Test
    fun dayWithoutUnlock_isNotUsable() {
        val screenOnly = listOf(event("2026-12-09T07:00", UnlockEventType.SCREEN_ON))

        assertEquals(emptyList<UsableDay>(), usableDays(screenOnly))
    }

    @Test
    fun dayWithAppUseLongBeforeTheFirstEvent_isNotUsable() {
        // Seen on the demo phone on 2026-11-13: KinSync was closed until the evening.
        val days = usableDays(
            events = listOf(event("2026-12-08T20:00"), event("2026-12-09T07:00")),
            appUsage = listOf(app("2026-12-08T07:00"), app("2026-12-09T07:00")),
        )

        assertEquals(listOf(LocalDate.of(2026, 12, 9)), days.map { it.date })
    }

    @Test
    fun appUseUpToFiveMinutesBeforeTheFirstEvent_isAccepted() {
        val events = listOf(event("2026-12-09T07:05"))

        assertEquals(1, usableDays(events, listOf(app("2026-12-09T07:00"))).size)
        assertEquals(0, usableDays(events, listOf(app("2026-12-09T06:59"))).size)
    }

    @Test
    fun alarmOnTheLockScreen_isNotAGap() {
        val days = usableDays(
            events = listOf(event("2026-12-09T06:00", UnlockEventType.SCREEN_ON), event("2026-12-09T07:00")),
            appUsage = listOf(app("2026-12-09T06:00")),
        )

        assertEquals(listOf(240), days.map { it.firstUnlockMinute })
    }

    @Test
    fun days_areInOrder() {
        val days = usableDays(listOf(event("2026-12-09T07:00"), event("2026-12-07T07:00"), event("2026-12-08T07:00")))

        assertEquals(listOf(7, 8, 9), days.map { it.date.dayOfMonth })
    }

    @Test
    fun vacationDays_areNotUsable() {
        val days = usableDays(
            events = (5..9).map { event("2026-12-0${it}T07:00") } + event("2026-12-09T02:00"),
            vacations = listOf(VacationPeriod(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 8))),
        )

        assertEquals(listOf(5, 9), days.map { it.date.dayOfMonth })
        assertEquals(listOf(1, 1), days.map { it.unlockCount })
    }
}
