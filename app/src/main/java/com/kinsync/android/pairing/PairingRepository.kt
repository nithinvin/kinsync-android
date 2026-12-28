package com.kinsync.android.pairing

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.network.KinSyncApiClient
import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.StateFlow

/** Registers this phone and links it to other people (FR-1). */
class PairingRepository(
    private val apiClient: KinSyncApiClient,
    private val sessionStore: SessionStore,
) {
    /** This phone's registration; null until [register] succeeded. */
    val session: StateFlow<DeviceSession?> = sessionStore.session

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
