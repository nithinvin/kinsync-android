package com.kinsync.android.lastactive

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class LastActiveOutcome { DONE, RETRY_LATER }

/**
 * Tells the backend when the phone was last used, or to delete that time (FR-9).
 *
 * This runs by itself every hour, so it must never say anything about the check-in: a phone that
 * reports without a person would hide an emergency (ADR-0008). It therefore knows neither the
 * heartbeat nor the nudge.
 */
class LastActiveSender(
    private val repository: PairingRepository,
    private val store: SharingStore,
    /** When the phone was last used, seen from the given time. */
    private val lastPhoneUse: suspend (Long) -> Long?,
    private val mayCollect: () -> Boolean,
    private val now: () -> Instant = Instant::now,
) {
    /** Sending and deleting wait for each other, so a late report never brings a deleted time back. */
    private val mutex = Mutex()

    /** Brings the backend in line with the elder's choice: sends the time, or deletes it. */
    suspend fun sync(): LastActiveOutcome = mutex.withLock {
        if (!isRegisteredElder()) return LastActiveOutcome.DONE
        val sharing = store.state.value
        when {
            sharing.isOn -> send()
            sharing.isDeletionPending -> delete()
            else -> LastActiveOutcome.DONE
        }
    }

    private suspend fun send(): LastActiveOutcome {
        if (!mayCollect()) return LastActiveOutcome.DONE
        val lastUse = lastPhoneUse(now().toEpochMilli()) ?: return LastActiveOutcome.DONE
        val lastActiveAt = Instant.ofEpochMilli(lastUse).truncatedTo(ChronoUnit.SECONDS)
        return outcomeOf(repository.reportLastActive(lastActiveAt))
    }

    /** Needs no consent: it only takes something back. */
    private suspend fun delete(): LastActiveOutcome {
        val result = repository.deleteLastActive()
        if (result is ApiResult.Success) store.confirmDeletion()
        return outcomeOf(result)
    }

    /** If the registration is gone, the backend has nothing about this phone any more. */
    private fun outcomeOf(result: ApiResult<Unit>): LastActiveOutcome {
        val isLater = result is ApiResult.Failure && result.reason != ApiFailure.Unauthorized
        return if (isLater) LastActiveOutcome.RETRY_LATER else LastActiveOutcome.DONE
    }

    private fun isRegisteredElder(): Boolean =
        !repository.isWithdrawing.value && repository.session.value?.role == ProfileRole.ELDER
}
