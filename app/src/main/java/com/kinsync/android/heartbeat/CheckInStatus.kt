package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.Baseline
import java.time.Instant

/** What the elder sees about the check-ins with the backend. */
sealed interface CheckInStatus {
    /** The usual day is not known yet, so nothing is sent (FR-3.2). */
    data class Learning(val usableDayCount: Int) : CheckInStatus

    /** The next unlock will be reported. */
    data object WaitingForActivity : CheckInStatus

    /** An activity could not be reported yet. */
    data object NotDelivered : CheckInStatus

    /** The usual window has ended without activity, so KinSync asks the elder (FR-4.2). */
    data class Overdue(val activityEpochMillis: Long) : CheckInStatus

    data class Delivered(val activityEpochMillis: Long, val deadlineEpochMillis: Long) : CheckInStatus

    companion object {
        /** [state] may belong to an earlier registration; it then says nothing about [profileId]. */
        fun of(
            baseline: Baseline?,
            state: HeartbeatState,
            profileId: String?,
            nowEpochMillis: Long,
            rules: CheckInRules = CheckInRules(),
        ): CheckInStatus {
            val current = if (state.profileId == profileId) state else HeartbeatState()
            val activity = current.sentActivityEpochMillis
            val deadline = current.sentDeadlineEpochMillis
            return when {
                current.pendingActivityEpochMillis != null -> NotDelivered
                activity != null && deadline != null && !isOverdue(deadline, nowEpochMillis, rules) ->
                    Delivered(activity, deadline)
                baseline?.usualDay == null -> Learning(baseline?.usableDayCount ?: 0)
                activity != null && deadline != null -> Overdue(activity)
                else -> WaitingForActivity
            }
        }

        private fun isOverdue(deadlineEpochMillis: Long, nowEpochMillis: Long, rules: CheckInRules): Boolean =
            nowEpochMillis >= rules.before(Instant.ofEpochMilli(deadlineEpochMillis)).nudgeAt.toEpochMilli()
    }
}
