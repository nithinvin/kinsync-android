package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.baseline.UsualDay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** By when the next sign of activity must reach the backend (kinsync-docs ADR-0007). */
object CheckInDeadline {
    /** Time to answer the nudge after the usual window has ended (FR-4.3). */
    private const val GRACE_MINUTES = 30L

    /** Extra time for a heartbeat that is delivered late. */
    private const val DELIVERY_ALLOWANCE_MINUTES = 15L

    /**
     * End of the usual window on the day after [activityEpochMillis], plus grace period and
     * allowance. It depends on when the elder was active, never on when the heartbeat is sent, so
     * a late retry cannot push the deadline further away.
     */
    fun after(activityEpochMillis: Long, usualDay: UsualDay, zoneId: ZoneId): Instant {
        val nextDay = ElderDay.dateOf(activityEpochMillis, zoneId).plusDays(1)
        return nextDay.atTime(LocalTime.of(ElderDay.START_HOUR, 0))
            .plusMinutes(usualDay.windowEndMinute + GRACE_MINUTES + DELIVERY_ALLOWANCE_MINUTES)
            .atZone(zoneId)
            .toInstant()
    }
}
