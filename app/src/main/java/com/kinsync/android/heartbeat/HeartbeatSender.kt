package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import com.kinsync.android.vacation.VacationPeriod
import java.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether a heartbeat still has to be delivered. */
enum class HeartbeatOutcome { DONE, RETRY_LATER }

/**
 * Tells the backend that the elder was active and by when the next activity is expected (FR-7.2).
 *
 * Only [onActivity] and [onVacationChange] can start a heartbeat, and they must be called for real
 * activity of a person only (ADR-0007). [sendPending] just repeats a heartbeat that was not delivered; it never makes a
 * new one, because a phone that reports by itself would hide an emergency.
 */
class HeartbeatSender(
    private val repository: PairingRepository,
    private val store: HeartbeatStore,
    private val usualDay: suspend () -> UsualDay?,
    private val vacations: suspend () -> List<VacationPeriod>,
    private val mayCollect: () -> Boolean,
    private val rules: CheckInRules = CheckInRules(),
    /** Asked every time, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    private val mutex = Mutex()

    /** Reports activity if it says something new, see [CheckInRules.isWorthReporting]. */
    suspend fun onActivity(activityEpochMillis: Long): HeartbeatOutcome =
        report(activityEpochMillis, isAlwaysReported = false)

    /** The elder has just changed the vacation: the deadline that the backend holds may be wrong now. */
    suspend fun onVacationChange(tappedAtEpochMillis: Long): HeartbeatOutcome =
        report(tappedAtEpochMillis, isAlwaysReported = true)

    private suspend fun report(activityEpochMillis: Long, isAlwaysReported: Boolean): HeartbeatOutcome = mutex.withLock {
        val profileId = registeredElderId() ?: return HeartbeatOutcome.DONE
        if (usualDay() == null) return HeartbeatOutcome.DONE
        val state = stateFor(profileId)
        if (!isAlwaysReported && !rules.isWorthReporting(activityEpochMillis, state, clock().zone)) {
            if (state.isSentDeadlineRelaxed) {
                // The backend need not know, but the 24 hours until the question start again.
                store.save(state.copy(unreportedActivityEpochMillis = activityEpochMillis))
            }
            return HeartbeatOutcome.DONE
        }

        store.save(state.copy(pendingActivityEpochMillis = activityEpochMillis))
        deliver(profileId)
    }

    suspend fun sendPending(): HeartbeatOutcome = mutex.withLock {
        val profileId = registeredElderId() ?: return HeartbeatOutcome.DONE
        deliver(profileId)
    }

    private suspend fun deliver(profileId: String): HeartbeatOutcome {
        val state = stateFor(profileId)
        val activity = state.pendingActivityEpochMillis ?: return HeartbeatOutcome.DONE
        val usualDay = usualDay() ?: return HeartbeatOutcome.DONE
        val now = clock()
        val times = rules.after(activity, usualDay, vacations(), now.zone)
        if (!times.deadline.isAfter(now.instant())) {
            // Too late to be useful: only new activity can say that the elder is well.
            store.save(state.copy(pendingActivityEpochMillis = null))
            return HeartbeatOutcome.DONE
        }

        val attempt = state.copy(profileId = profileId, sequence = state.sequence + 1)
        store.save(attempt)
        return when (val result = repository.sendHeartbeat(attempt.sequence, times.deadline)) {
            is ApiResult.Success -> {
                store.save(attempt.delivered(activity, times))
                HeartbeatOutcome.DONE
            }
            // The registration is gone, so there is nobody to report to any more.
            is ApiResult.Failure -> if (result.reason == ApiFailure.Unauthorized) {
                HeartbeatOutcome.DONE
            } else {
                HeartbeatOutcome.RETRY_LATER
            }
        }
    }

    private fun HeartbeatState.delivered(activityEpochMillis: Long, times: CheckInTimes) = copy(
        pendingActivityEpochMillis = null,
        sentActivityEpochMillis = activityEpochMillis,
        sentDeadlineEpochMillis = times.deadline.toEpochMilli(),
        isSentDeadlineRelaxed = times.isRelaxed,
        unreportedActivityEpochMillis = null,
    )

    private fun registeredElderId(): String? {
        if (!mayCollect() || repository.isWithdrawing.value) return null
        return repository.session.value?.takeIf { it.role == ProfileRole.ELDER }?.profileId
    }

    /** A new registration starts from zero: the backend knows nothing about it yet. */
    private fun stateFor(profileId: String): HeartbeatState =
        store.state.value.takeIf { it.profileId == profileId } ?: HeartbeatState(profileId = profileId)
}
