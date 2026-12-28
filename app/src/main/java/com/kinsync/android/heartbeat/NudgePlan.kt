package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import java.time.Instant
import java.time.ZoneId

enum class NudgePhase {
    /** Everything is as usual. */
    NONE,

    /** The usual window has ended without activity: ask the elder (FR-4.2). */
    ASKING,

    /** Nobody answered during the grace period: the check-in was missed (FR-4.3). */
    MISSED,
}

/** What to show now, and when to look again. */
data class NudgePlan(val phase: NudgePhase, val nextChange: Instant?) {
    companion object {
        private val NOTHING = NudgePlan(NudgePhase.NONE, nextChange = null)

        /**
         * Follows the deadline of the latest activity, also of one that the backend has not
         * confirmed yet. Without a usual day nothing could be reported, so nobody is asked.
         */
        fun of(state: HeartbeatState, usualDay: UsualDay?, rules: CheckInRules, now: Instant, zoneId: ZoneId): NudgePlan {
            if (usualDay == null) return NOTHING
            val pendingActivity = state.pendingActivityEpochMillis
            val sentDeadline = state.sentDeadlineEpochMillis
            val times = when {
                pendingActivity != null -> rules.after(pendingActivity, usualDay, zoneId)
                sentDeadline != null -> rules.before(Instant.ofEpochMilli(sentDeadline))
                else -> return NOTHING
            }
            return when {
                now.isBefore(times.nudgeAt) -> NudgePlan(NudgePhase.NONE, times.nudgeAt)
                now.isBefore(times.missedAt) -> NudgePlan(NudgePhase.ASKING, times.missedAt)
                else -> NudgePlan(NudgePhase.MISSED, nextChange = null)
            }
        }
    }
}
