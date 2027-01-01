package com.kinsync.android.alerts

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole

enum class PushTokenOutcome { DONE, RETRY_LATER }

/**
 * Tells the backend under which address Firebase reaches this phone: a caregiver's for alerts (FR-5.1), an
 * elder's for "Check now" (FR-9.3).
 */
class PushTokenSender(
    private val repository: PairingRepository,
    /** Asks Firebase for the address; null if it cannot be had right now. */
    private val currentToken: suspend () -> String?,
    /** Whether the elder has agreed to the current consent text. */
    private val mayCollect: () -> Boolean,
) {
    /** Firebase is not even contacted for a phone that gets no pushes. */
    suspend fun send(): PushTokenOutcome {
        if (!getsPushes()) return PushTokenOutcome.DONE
        val token = currentToken() ?: return PushTokenOutcome.RETRY_LATER
        val result = repository.sendPushToken(token)
        val isLater = result is ApiResult.Failure && result.reason != ApiFailure.Unauthorized
        return if (isLater) PushTokenOutcome.RETRY_LATER else PushTokenOutcome.DONE
    }

    private fun getsPushes(): Boolean = when (repository.session.value?.role) {
        ProfileRole.CAREGIVER -> true
        ProfileRole.ELDER -> mayCollect() && !repository.isWithdrawing.value
        null -> false
    }
}
