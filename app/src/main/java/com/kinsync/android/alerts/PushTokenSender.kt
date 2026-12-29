package com.kinsync.android.alerts

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole

enum class PushTokenOutcome { DONE, RETRY_LATER }

/** Tells the backend under which address Firebase reaches this caregiver's phone (FR-5.1). */
class PushTokenSender(
    private val repository: PairingRepository,
    /** Asks Firebase for the address; null if it cannot be had right now. */
    private val currentToken: suspend () -> String?,
) {
    /** An elder's phone gets no pushes, so Firebase is not even contacted there. */
    suspend fun send(): PushTokenOutcome {
        if (repository.session.value?.role != ProfileRole.CAREGIVER) return PushTokenOutcome.DONE
        val token = currentToken() ?: return PushTokenOutcome.RETRY_LATER
        val result = repository.sendPushToken(token)
        val isLater = result is ApiResult.Failure && result.reason != ApiFailure.Unauthorized
        return if (isLater) PushTokenOutcome.RETRY_LATER else PushTokenOutcome.DONE
    }
}
