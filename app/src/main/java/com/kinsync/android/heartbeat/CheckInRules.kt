package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.baseline.UsualDay
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** What happens, and when, if the elder does not become active again. */
data class CheckInTimes(
    /** The usual window has ended: the elder is asked whether everything is OK (FR-4.2). */
    val nudgeAt: Instant,
    /** The grace period has ended: the check-in counts as missed (FR-4.3). */
    val missedAt: Instant,
    /** The backend tells the family (FR-4.4). */
    val deadline: Instant,
)

/**
 * The times around the next check-in (kinsync-docs ADR-0007).
 *
 * With [testWindowMinutes] above zero the usual window ends that many minutes after each activity
 * and the grace period is equally short, so that a demo does not take a day.
 */
class CheckInRules(private val testWindowMinutes: Long = 0) {
    val isTestTiming: Boolean = testWindowMinutes > 0

    private val grace = Duration.ofMinutes(if (isTestTiming) testWindowMinutes else GRACE_MINUTES)
    private val deliveryAllowance =
        Duration.ofMinutes(if (isTestTiming) TEST_DELIVERY_ALLOWANCE_MINUTES else DELIVERY_ALLOWANCE_MINUTES)

    /**
     * The window ends on the day after [activityEpochMillis]. The times depend on when the elder
     * was active, never on when the heartbeat is sent, so a late retry cannot push them away.
     */
    fun after(activityEpochMillis: Long, usualDay: UsualDay, zoneId: ZoneId): CheckInTimes {
        val windowEnd = if (isTestTiming) {
            Instant.ofEpochMilli(activityEpochMillis).plus(Duration.ofMinutes(testWindowMinutes))
        } else {
            ElderDay.dateOf(activityEpochMillis, zoneId).plusDays(1)
                .atTime(LocalTime.of(ElderDay.START_HOUR, 0))
                .plusMinutes(usualDay.windowEndMinute.toLong())
                .atZone(zoneId)
                .toInstant()
        }
        return before(windowEnd.plus(grace).plus(deliveryAllowance))
    }

    /** The times that belong to a deadline the backend already has. */
    fun before(deadline: Instant): CheckInTimes {
        val missedAt = deadline.minus(deliveryAllowance)
        return CheckInTimes(nudgeAt = missedAt.minus(grace), missedAt = missedAt, deadline = deadline)
    }

    /**
     * Whether [activityEpochMillis] has to be reported. The first activity of each of the elder's
     * days is; later ones say nothing new, unless the elder was already asked or overdue.
     */
    fun isWorthReporting(activityEpochMillis: Long, state: HeartbeatState, zoneId: ZoneId): Boolean {
        val sentActivity = state.sentActivityEpochMillis ?: return true
        val sentDeadline = state.sentDeadlineEpochMillis ?: return true
        if (isTestTiming) return true
        val isOverdue = !Instant.ofEpochMilli(activityEpochMillis)
            .isBefore(before(Instant.ofEpochMilli(sentDeadline)).nudgeAt)
        return isOverdue || ElderDay.dateOf(sentActivity, zoneId) != ElderDay.dateOf(activityEpochMillis, zoneId)
    }

    private companion object {
        /** Time to answer the nudge. */
        const val GRACE_MINUTES = 30L

        /** Extra time for a heartbeat that is delivered late. */
        const val DELIVERY_ALLOWANCE_MINUTES = 15L
        const val TEST_DELIVERY_ALLOWANCE_MINUTES = 1L
    }
}
