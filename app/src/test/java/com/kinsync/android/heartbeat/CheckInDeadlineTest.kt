package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInDeadlineTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")

    private fun usualDay(windowEndMinute: Int) = UsualDay(
        firstUnlockMinute = 240,
        firstUnlockSpreadMinutes = 20,
        windowStartMinute = 180,
        windowEndMinute = windowEndMinute,
        unlockCount = 30,
        activeHours = setOf(7),
    )

    /** The window ends at 08:00, as in the example of ADR-0007. */
    private val untilEight = usualDay(windowEndMinute = 5 * 60)

    private fun at(text: String, zoneId: ZoneId = kolkata): Instant = LocalDateTime.parse(text).atZone(zoneId).toInstant()

    private fun after(activity: Instant, usualDay: UsualDay = untilEight, zoneId: ZoneId = kolkata): Instant =
        CheckInDeadline.after(activity.toEpochMilli(), usualDay, zoneId)

    @Test
    fun `example from the ADR`() {
        assertEquals(at("2027-01-19T08:45"), after(at("2027-01-18T07:05")))
    }

    @Test
    fun `the time of the activity within the day does not matter`() {
        assertEquals(at("2027-01-19T08:45"), after(at("2027-01-18T03:00")))
        assertEquals(at("2027-01-19T08:45"), after(at("2027-01-18T23:59")))
    }

    @Test
    fun `activity after midnight still belongs to the day before`() {
        assertEquals(at("2027-01-18T08:45"), after(at("2027-01-18T02:59")))
    }

    @Test
    fun `the clock time is kept when summer time starts`() {
        val berlin = ZoneId.of("Europe/Berlin")

        val deadline = after(at("2027-03-27T07:05", berlin), zoneId = berlin)

        assertEquals(at("2027-03-28T08:45", berlin), deadline)
    }

    @Test
    fun `the longest possible deadline is within the 72 hours the backend accepts`() {
        val activity = at("2027-01-18T03:00")

        val deadline = after(activity, usualDay(windowEndMinute = 24 * 60))

        assertTrue(Duration.between(activity, deadline) < Duration.ofHours(72))
    }
}
