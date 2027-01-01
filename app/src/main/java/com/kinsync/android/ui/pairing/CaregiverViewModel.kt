package com.kinsync.android.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingLimits
import com.kinsync.android.pairing.PairingRepository
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How far one "Check now" has got (FR-9.3). */
sealed interface CheckState {
    data object Asking : CheckState
    data object Answered : CheckState

    /** A report from [requestedAt] on can still arrive later, with the next hourly update. */
    data class NoAnswer(val requestedAt: Instant) : CheckState
    data class Failed(val reason: ApiFailure) : CheckState
}

data class CaregiverUiState(
    /** The elders this caregiver is linked to; null until the list was loaded once. */
    val elders: List<LinkedPerson>? = null,
    /** The latest "Check now" for each elder, by pairing. */
    val checks: Map<String, CheckState> = emptyMap(),
    val code: String = "",
    val isRedeeming: Boolean = false,
    /** Name of the elder who was connected last. */
    val justConnected: String? = null,
    val listFailure: ApiFailure? = null,
    val redeemFailure: ApiFailure? = null,
) {
    val canRedeem: Boolean
        get() = !isRedeeming && code.length == PairingLimits.CODE_LENGTH
}

/** How long "Check now" waits for the elder's phone, and how often it looks (api-contract.md §4). */
data class CheckTiming(
    val pollMillis: Long = 3_000,
    val timeoutMillis: Long = 30_000,
    /** How long the result stays on screen. */
    val resultMillis: Long = 60_000,
)

/** The caregiver's side of pairing (FR-1.3) and the last active time of the elders (FR-9). */
class CaregiverViewModel(
    private val repository: PairingRepository,
    private val timing: CheckTiming = CheckTiming(),
) : ViewModel() {
    private val _state = MutableStateFlow(CaregiverUiState())
    val state: StateFlow<CaregiverUiState> = _state.asStateFlow()

    /** Keeps the list up to date until cancelled; run it only while the screen is visible. */
    suspend fun keepUpToDate() {
        while (true) {
            loadElders()
            delay(REFRESH_INTERVAL_MILLIS)
        }
    }

    fun refresh() {
        viewModelScope.launch { loadElders() }
    }

    private suspend fun loadElders() {
        val result = repository.listPairings()
        _state.update { current ->
            when (result) {
                is ApiResult.Failure -> current.copy(listFailure = result.reason)
                is ApiResult.Success -> current.copy(
                    elders = result.value,
                    checks = current.checks.withoutLateAnswers(result.value),
                    listFailure = null,
                )
            }
        }
    }

    /** "Did not answer" would be wrong once the phone has reported after all. */
    private fun Map<String, CheckState>.withoutLateAnswers(elders: List<LinkedPerson>): Map<String, CheckState> =
        filterNot { (pairingId, check) ->
            check is CheckState.NoAnswer && elders.hasReportedSince(pairingId, check.requestedAt)
        }

    private fun List<LinkedPerson>.hasReportedSince(pairingId: String, requestedAt: Instant): Boolean {
        val lastActive = firstOrNull { it.pairingId == pairingId }?.lastActive ?: return false
        return !lastActive.reportedAt.isBefore(requestedAt)
    }

    /** Asks the elder's phone and waits for its answer for a short time. */
    fun checkNow(elder: LinkedPerson) {
        val pairingId = elder.pairingId
        if (_state.value.checks[pairingId] == CheckState.Asking) return
        setCheck(pairingId, CheckState.Asking)
        viewModelScope.launch {
            val check = when (val result = repository.requestLastActive(elder.profileId)) {
                is ApiResult.Failure -> {
                    // Too early means that someone else has just asked, so there may be a newer time.
                    loadElders()
                    CheckState.Failed(result.reason)
                }
                is ApiResult.Success -> waitForAnswer(pairingId, result.value)
            }
            setCheck(pairingId, check)
            if (check !is CheckState.NoAnswer) {
                delay(timing.resultMillis)
                _state.update { if (it.checks[pairingId] === check) it.copy(checks = it.checks - pairingId) else it }
            }
        }
    }

    private suspend fun waitForAnswer(pairingId: String, requestedAt: Instant): CheckState {
        val hasAnswered = withTimeoutOrNull(timing.timeoutMillis) {
            do {
                delay(timing.pollMillis)
                loadElders()
            } while (!_state.value.elders.orEmpty().hasReportedSince(pairingId, requestedAt))
            true
        }
        return if (hasAnswered == true) CheckState.Answered else CheckState.NoAnswer(requestedAt)
    }

    private fun setCheck(pairingId: String, check: CheckState) =
        _state.update { it.copy(checks = it.checks + (pairingId to check)) }

    /** Keeps the digits only, so a code typed or pasted as "042 917" works too. */
    fun onCodeChange(input: String) {
        val digits = input.filter { it in '0'..'9' }.take(PairingLimits.CODE_LENGTH)
        _state.update { it.copy(code = digits, redeemFailure = null) }
    }

    fun redeem() {
        val current = _state.value
        if (!current.canRedeem) return
        _state.update { it.copy(isRedeeming = true, redeemFailure = null, justConnected = null) }
        viewModelScope.launch {
            when (val result = repository.redeemPairingCode(current.code)) {
                is ApiResult.Failure -> _state.update {
                    it.copy(isRedeeming = false, redeemFailure = result.reason)
                }
                is ApiResult.Success -> {
                    _state.update {
                        it.copy(isRedeeming = false, code = "", justConnected = result.value.displayName)
                    }
                    refresh()
                }
            }
        }
    }

    private companion object {
        const val REFRESH_INTERVAL_MILLIS = 60_000L
    }

    class Factory(private val repository: PairingRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(CaregiverViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return CaregiverViewModel(repository) as T
        }
    }
}
