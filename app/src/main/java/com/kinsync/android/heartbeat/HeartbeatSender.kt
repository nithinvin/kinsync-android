package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether a heartbeat still has to be delivered. */
enum class HeartbeatOutcome { DONE, RETRY_LATER }

/**
 * Tells the backend that the elder was active and by when the next activity is expected (FR-7.2).
 *
 * Only [onActivity] can start a heartbeat, and it must be called for real activity of a person
 * only (ADR-0007). [sendPending] just repeats a heartbeat that was not delivered; it never makes a
 * new one, because a phone that reports by itself would hide an emergency.
 */
class HeartbeatSender(
    private val repository: PairingRepository,
    private val store: HeartbeatStore,
    private val usualDay: suspend () -> UsualDay?,
    private val mayCollect: () -> Boolean,
    /** Asked every time, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    private val mutex = Mutex()

    /** Sends the first activity of each of the elder's days; later ones say nothing new. */
    suspend fun onActivity(activityEpochMillis: Long): HeartbeatOutcome = mutex.withLock {
        val profileId = registeredElderId() ?: return HeartbeatOutcome.DONE
        if (usualDay() == null) return HeartbeatOutcome.DONE
        val state = stateFor(profileId)
        if (isSameElderDay(state.sentActivityEpochMillis, activityEpochMillis)) return HeartbeatOutcome.DONE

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
        val deadline = CheckInDeadline.after(activity, usualDay, now.zone)
        if (!deadline.isAfter(now.instant())) {
            // Too late to be useful: only new activity can say that the elder is well.
            store.save(state.copy(pendingActivityEpochMillis = null))
            return HeartbeatOutcome.DONE
        }

        val attempt = state.copy(profileId = profileId, sequence = state.sequence + 1)
        store.save(attempt)
        return when (val result = repository.sendHeartbeat(attempt.sequence, deadline)) {
            is ApiResult.Success -> {
                store.save(attempt.delivered(activity, deadline))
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

    private fun HeartbeatState.delivered(activityEpochMillis: Long, deadline: Instant) = copy(
        pendingActivityEpochMillis = null,
        sentActivityEpochMillis = activityEpochMillis,
        sentDeadlineEpochMillis = deadline.toEpochMilli(),
    )

    private fun registeredElderId(): String? {
        if (!mayCollect() || repository.isWithdrawing.value) return null
        return repository.session.value?.takeIf { it.role == ProfileRole.ELDER }?.profileId
    }

    /** A new registration starts from zero: the backend knows nothing about it yet. */
    private fun stateFor(profileId: String): HeartbeatState =
        store.state.value.takeIf { it.profileId == profileId } ?: HeartbeatState(profileId = profileId)

    private fun isSameElderDay(firstEpochMillis: Long?, secondEpochMillis: Long): Boolean {
        if (firstEpochMillis == null) return false
        val zoneId = clock().zone
        return ElderDay.dateOf(firstEpochMillis, zoneId) == ElderDay.dateOf(secondEpochMillis, zoneId)
    }
}
