package com.kinsync.android.pairing

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.network.KinSyncApiClient
import java.security.GeneralSecurityException
import java.time.Instant
import kotlinx.coroutines.flow.StateFlow

/** Registers this phone and links it to other people (FR-1). */
class PairingRepository(
    private val apiClient: KinSyncApiClient,
    private val sessionStore: SessionStore,
) {
    /** This phone's registration; null until [register] succeeded. */
    val session: StateFlow<DeviceSession?> = sessionStore.session

    /** True from [startWithdrawal] until the backend has confirmed it. */
    val isWithdrawing: StateFlow<Boolean> = sessionStore.isWithdrawing

    /** Creates a profile for this phone and keeps its token. */
    suspend fun register(role: ProfileRole, displayName: String): ApiResult<Unit> =
        when (val result = apiClient.register(role, displayName)) {
            is ApiResult.Failure -> result
            is ApiResult.Success -> try {
                sessionStore.save(result.value)
                ApiResult.Success(Unit)
            } catch (_: GeneralSecurityException) {
                ApiResult.Failure(ApiFailure.Unexpected)
            }
        }

    suspend fun createPairingCode(): ApiResult<PairingCode> = withToken(apiClient::createPairingCode)

    suspend fun redeemPairingCode(code: String): ApiResult<LinkedPerson> =
        withToken { token -> apiClient.redeemPairingCode(token, code) }

    suspend fun listPairings(): ApiResult<List<LinkedPerson>> = withToken(apiClient::listPairings)

    suspend fun sendHeartbeat(sequence: Long, nextDeadline: Instant): ApiResult<Unit> =
        withToken { token -> apiClient.sendHeartbeat(token, sequence, nextDeadline) }

    /**
     * Remembers that this phone's profile has to be deleted; [withdraw] then does it. Returns false
     * if the phone is not registered, so that there is nothing to delete.
     */
    suspend fun startWithdrawal(): Boolean {
        if (session.value == null) return false
        sessionStore.markWithdrawing()
        return true
    }

    /** Deletes this phone's profile at the backend and then its registration here. */
    suspend fun withdraw(): ApiResult<Unit> {
        val result = withToken(apiClient::deleteProfile)
        // A refused token means that the profile is already gone (api-contract.md §4).
        val isGone = result is ApiResult.Success ||
            (result is ApiResult.Failure && result.reason == ApiFailure.Unauthorized)
        if (!isGone) return result
        sessionStore.clear()
        return ApiResult.Success(Unit)
    }

    /**
     * Runs a call with this phone's token. If the backend no longer knows the token, the
     * registration is useless and is removed, so that the person is asked to register again.
     */
    private suspend fun <T> withToken(call: suspend (String) -> ApiResult<T>): ApiResult<T> {
        val token = session.value?.token ?: return ApiResult.Failure(ApiFailure.Unauthorized)
        val result = call(token)
        val isTokenRefused = result is ApiResult.Failure && result.reason == ApiFailure.Unauthorized
        if (isTokenRefused && session.value?.token == token) {
            sessionStore.clear()
        }
        return result
    }
}
