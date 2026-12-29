package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.vacation.VacationPeriod
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInRulesTest {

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
        CheckInRules().after(activity.toEpochMilli(), usualDay, emptyList(), zoneId).deadline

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

    @Test
    fun `the elder is asked at the end of the window and has 30 minutes to answer`() {
        val times = CheckInRules().after(at("2027-01-18T07:05").toEpochMilli(), untilEight, emptyList(), kolkata)

        assertEquals(at("2027-01-19T08:00"), times.nudgeAt)
        assertEquals(at("2027-01-19T08:30"), times.missedAt)
        assertEquals(false, times.isRelaxed)
        val sent = HeartbeatState(sentActivityEpochMillis = 0, sentDeadlineEpochMillis = times.deadline.toEpochMilli())
        assertEquals(times, CheckInRules().sent(sent))
    }

    private fun isWorthReporting(activity: String, rules: CheckInRules = CheckInRules()): Boolean {
        val sent = HeartbeatState(
            profileId = "p1",
            sequence = 1,
            sentActivityEpochMillis = at("2027-01-18T07:05").toEpochMilli(),
            sentDeadlineEpochMillis = at("2027-01-19T08:45").toEpochMilli(),
        )
        return rules.isWorthReporting(at(activity).toEpochMilli(), sent, kolkata)
    }

    @Test
    fun `only the first activity of a day is worth reporting`() {
        assertEquals(false, isWorthReporting("2027-01-18T20:00"))
        assertEquals(false, isWorthReporting("2027-01-19T02:59"))
        assertEquals(true, isWorthReporting("2027-01-19T03:00"))
        assertTrue(CheckInRules().isWorthReporting(0, HeartbeatState("p1"), kolkata))
    }

    @Test
    fun `an overdue elder is reported even on the same day`() {
        val sent = HeartbeatState(
            sentActivityEpochMillis = at("2027-01-18T07:05").toEpochMilli(),
            sentDeadlineEpochMillis = at("2027-01-18T09:00").toEpochMilli(),
        )

        assertEquals(false, CheckInRules().isWorthReporting(at("2027-01-18T08:14").toEpochMilli(), sent, kolkata))
        assertEquals(true, CheckInRules().isWorthReporting(at("2027-01-18T08:15").toEpochMilli(), sent, kolkata))
    }

    @Test
    fun `test timing is short and reports every activity`() {
        val rules = CheckInRules(testWindowMinutes = 2)

        val times = rules.after(at("2027-01-18T10:00").toEpochMilli(), untilEight, emptyList(), kolkata)

        assertEquals(at("2027-01-18T10:02"), times.nudgeAt)
        assertEquals(at("2027-01-18T10:04"), times.missedAt)
        assertEquals(at("2027-01-18T10:05"), times.deadline)
        assertTrue(rules.isTestTiming)
        assertEquals(false, CheckInRules().isTestTiming)
        assertTrue(isWorthReporting("2027-01-18T07:06", rules))
    }

    /** From Tuesday 19 to Thursday 21 January. */
    private val vacation = listOf(VacationPeriod(LocalDate.of(2027, 1, 19), LocalDate.of(2027, 1, 21)))

    private fun inVacation(activity: String, rules: CheckInRules = CheckInRules()) =
        rules.after(at(activity).toEpochMilli(), untilEight, vacation, kolkata)

    @Test
    fun `in a vacation the elder is asked after 24 hours, as in the ADR`() {
        val times = inVacation("2027-01-19T10:00")

        assertEquals(at("2027-01-20T10:00"), times.nudgeAt)
        assertEquals(at("2027-01-20T10:30"), times.missedAt)
        assertEquals(at("2027-01-20T13:45"), times.deadline)
        assertTrue(times.isRelaxed)
    }

    @Test
    fun `the relaxed limit starts on the day before the vacation and stops on its last day`() {
        assertEquals(at("2027-01-18T08:45"), inVacation("2027-01-18T02:59").deadline)
        assertEquals(at("2027-01-19T06:45"), inVacation("2027-01-18T03:00").deadline)
        assertEquals(at("2027-01-22T06:44"), inVacation("2027-01-21T02:59").deadline)
        assertEquals(at("2027-01-22T08:45"), inVacation("2027-01-21T03:00").deadline)
    }

    private fun relaxed(unreported: String? = null) = HeartbeatState(
        profileId = "p1",
        sentActivityEpochMillis = at("2027-01-19T10:00").toEpochMilli(),
        sentDeadlineEpochMillis = at("2027-01-20T13:45").toEpochMilli(),
        isSentDeadlineRelaxed = true,
        unreportedActivityEpochMillis = unreported?.let { at(it).toEpochMilli() },
    )

    @Test
    fun `the 24 hours count from the latest activity, also if it was not reported`() {
        val times = checkNotNull(CheckInRules().sent(relaxed(unreported = "2027-01-19T12:59")))

        assertEquals(at("2027-01-20T12:59"), times.nudgeAt)
        assertEquals(at("2027-01-20T13:29"), times.missedAt)
        assertEquals(at("2027-01-20T13:45"), times.deadline)
    }

    @Test
    fun `in a vacation activity is reported at most every 3 hours and once on a new day`() {
        fun isWorthReporting(activity: String) =
            CheckInRules().isWorthReporting(at(activity).toEpochMilli(), relaxed(), kolkata)

        assertEquals(false, isWorthReporting("2027-01-19T12:59"))
        assertEquals(true, isWorthReporting("2027-01-19T13:00"))
        val late = relaxed().copy(sentActivityEpochMillis = at("2027-01-20T02:30").toEpochMilli())
        assertEquals(true, CheckInRules().isWorthReporting(at("2027-01-20T03:10").toEpochMilli(), late, kolkata))
    }

    @Test
    fun `activity is always worth reporting while an earlier one is not delivered`() {
        val waiting = relaxed().copy(pendingActivityEpochMillis = at("2027-01-19T10:30").toEpochMilli())

        assertTrue(CheckInRules().isWorthReporting(at("2027-01-19T11:00").toEpochMilli(), waiting, kolkata))
    }

    @Test
    fun `test timing gives three times the window in a vacation`() {
        val times = inVacation("2027-01-19T10:00", CheckInRules(testWindowMinutes = 2))

        assertEquals(at("2027-01-19T10:06"), times.nudgeAt)
        assertEquals(at("2027-01-19T10:08"), times.missedAt)
        assertEquals(at("2027-01-19T10:09"), times.deadline)
    }
}
