package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.Baseline

/** What the elder sees about the check-ins with the backend. */
sealed interface CheckInStatus {
    /** The usual day is not known yet, so nothing is sent (FR-3.2). */
    data class Learning(val usableDayCount: Int) : CheckInStatus

    /** The next unlock will be reported. */
    data object WaitingForActivity : CheckInStatus

    /** An activity could not be reported yet. */
    data object NotDelivered : CheckInStatus

    data class Delivered(val activityEpochMillis: Long, val deadlineEpochMillis: Long) : CheckInStatus

    companion object {
        /** [state] may belong to an earlier registration; it then says nothing about [profileId]. */
        fun of(baseline: Baseline?, state: HeartbeatState, profileId: String?, nowEpochMillis: Long): CheckInStatus {
            val current = if (state.profileId == profileId) state else HeartbeatState()
            val activity = current.sentActivityEpochMillis
            val deadline = current.sentDeadlineEpochMillis
            return when {
                current.pendingActivityEpochMillis != null -> NotDelivered
                activity != null && deadline != null && deadline > nowEpochMillis -> Delivered(activity, deadline)
                baseline?.usualDay == null -> Learning(baseline?.usableDayCount ?: 0)
                else -> WaitingForActivity
            }
        }
    }
}
