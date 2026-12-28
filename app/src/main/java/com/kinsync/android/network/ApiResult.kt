package com.kinsync.android.network

/** Outcome of one call to the backend. */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val reason: ApiFailure) : ApiResult<Nothing>
}

/** Why a call failed, as far as the app needs to tell the cases apart (api-contract.md §4). */
sealed interface ApiFailure {
    /** No answer: no internet, a timeout, or the server is down. */
    data object Unreachable : ApiFailure

    /** 401: the backend does not know this phone's token (any more). */
    data object Unauthorized : ApiFailure

    /** 404, for example a wrong, used or expired pairing code. */
    data object NotFound : ApiFailure

    /** 409, for example an elder who already has three caregivers. */
    data object Conflict : ApiFailure

    /** 429: too many tries. [retryAfterSeconds] is null if the server did not say how long. */
    data class TooManyRequests(val retryAfterSeconds: Long?) : ApiFailure

    /** Any other answer, or an answer the app cannot read. */
    data object Unexpected : ApiFailure
}
