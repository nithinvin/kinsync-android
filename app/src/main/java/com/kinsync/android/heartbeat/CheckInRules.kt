package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.vacation.VacationPeriod
import com.kinsync.android.vacation.includes
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** What happens, and when, if the elder does not become active again. */
data class CheckInTimes(
    /**
     * The usual window, or in a vacation the relaxed limit, has ended: the elder is asked whether
     * everything is OK (FR-4.2).
     */
    val nudgeAt: Instant,
    /** The grace period has ended: the check-in counts as missed (FR-4.3). */
    val missedAt: Instant,
    /** The backend tells the family (FR-4.4). */
    val deadline: Instant,
    /** The next day is a vacation day, so the relaxed limit applies (FR-4.7). */
    val isRelaxed: Boolean = false,
)

/**
 * The times around the next check-in (kinsync-docs ADR-0007).
 *
 * With [testWindowMinutes] above zero the usual window ends that many minutes after each activity
 * and the grace period is equally short, so that a demo does not take a day. The relaxed limit of a
 * vacation is then [TEST_VACATION_FACTOR] times as long as the window.
 */
class CheckInRules(private val testWindowMinutes: Long = 0) {
    val isTestTiming: Boolean = testWindowMinutes > 0

    private val grace = Duration.ofMinutes(if (isTestTiming) testWindowMinutes else GRACE_MINUTES)
    private val deliveryAllowance =
        Duration.ofMinutes(if (isTestTiming) TEST_DELIVERY_ALLOWANCE_MINUTES else DELIVERY_ALLOWANCE_MINUTES)

    /** Time without activity in a vacation before the elder is asked. */
    private val vacationLimit =
        if (isTestTiming) Duration.ofMinutes(testWindowMinutes * TEST_VACATION_FACTOR) else Duration.ofHours(24)

    /** In a vacation activity is reported again after this time. Test timing reports all of it. */
    private val vacationReportInterval = if (isTestTiming) Duration.ZERO else Duration.ofHours(3)

    /**
     * The kind of the day after [activityEpochMillis] decides: on a normal day the usual window
     * applies, in a vacation the relaxed limit. The times depend on when the elder was active, never
     * on when the heartbeat is sent, so a late retry cannot push them away.
     */
    fun after(
        activityEpochMillis: Long,
        usualDay: UsualDay,
        vacations: List<VacationPeriod>,
        zoneId: ZoneId,
    ): CheckInTimes {
        val nextDay = ElderDay.dateOf(activityEpochMillis, zoneId).plusDays(1)
        if (vacations.includes(nextDay)) {
            val activity = Instant.ofEpochMilli(activityEpochMillis)
            // Later activity may stay unreported for a while, so the family has to wait that much longer.
            val deadline = activity.plus(vacationLimit).plus(vacationReportInterval).plus(grace).plus(deliveryAllowance)
            return relaxed(latestActivity = activity, deadline = deadline)
        }
        val windowEnd = if (isTestTiming) {
            Instant.ofEpochMilli(activityEpochMillis).plus(Duration.ofMinutes(testWindowMinutes))
        } else {
            nextDay
                .atTime(LocalTime.of(ElderDay.START_HOUR, 0))
                .plusMinutes(usualDay.windowEndMinute.toLong())
                .atZone(zoneId)
                .toInstant()
        }
        return before(windowEnd.plus(grace).plus(deliveryAllowance))
    }

    /** The times that belong to the deadline the backend already has; null if it has none. */
    fun sent(state: HeartbeatState): CheckInTimes? {
        val sentActivity = state.sentActivityEpochMillis ?: return null
        val deadline = Instant.ofEpochMilli(state.sentDeadlineEpochMillis ?: return null)
        if (!state.isSentDeadlineRelaxed) return before(deadline)
        val latestActivity = Instant.ofEpochMilli(state.unreportedActivityEpochMillis ?: sentActivity)
        return relaxed(latestActivity, deadline)
    }

    private fun relaxed(latestActivity: Instant, deadline: Instant): CheckInTimes {
        val nudgeAt = latestActivity.plus(vacationLimit)
        return CheckInTimes(nudgeAt, missedAt = nudgeAt.plus(grace), deadline, isRelaxed = true)
    }

    private fun before(deadline: Instant): CheckInTimes {
        val missedAt = deadline.minus(deliveryAllowance)
        return CheckInTimes(nudgeAt = missedAt.minus(grace), missedAt = missedAt, deadline = deadline)
    }

    /**
     * Whether [activityEpochMillis] has to be reported. The first activity of each of the elder's
     * days is; later ones say nothing new, unless the elder was already asked or overdue. In a
     * vacation later ones move the deadline, but the backend must not see how often the phone is used.
     */
    fun isWorthReporting(activityEpochMillis: Long, state: HeartbeatState, zoneId: ZoneId): Boolean {
        val sentActivity = state.sentActivityEpochMillis ?: return true
        val sentTimes = sent(state) ?: return true
        if (isTestTiming || state.pendingActivityEpochMillis != null) return true
        val activity = Instant.ofEpochMilli(activityEpochMillis)
        val isOverdue = !activity.isBefore(sentTimes.nudgeAt)
        val isDueAgain = sentTimes.isRelaxed &&
            !activity.isBefore(Instant.ofEpochMilli(sentActivity).plus(vacationReportInterval))
        return isOverdue || isDueAgain || ElderDay.dateOf(sentActivity, zoneId) != ElderDay.dateOf(activityEpochMillis, zoneId)
    }

    private companion object {
        /** Time to answer the nudge. */
        const val GRACE_MINUTES = 30L

        /** Extra time for a heartbeat that is delivered late. */
        const val DELIVERY_ALLOWANCE_MINUTES = 15L
        const val TEST_DELIVERY_ALLOWANCE_MINUTES = 1L
        const val TEST_VACATION_FACTOR = 3
    }
}
