package com.kinsync.android.ui.pairing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.AppContainer
import com.kinsync.android.baseline.Baseline
import com.kinsync.android.heartbeat.CheckInRules
import com.kinsync.android.heartbeat.CheckInStatus
import com.kinsync.android.heartbeat.HeartbeatState
import com.kinsync.android.lastactive.LastActiveWorker
import com.kinsync.android.lastactive.SharingState
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingCode
import com.kinsync.android.pairing.PairingLimits
import com.kinsync.android.pairing.PairingRepository
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class FamilyUiState(
    /** The linked caregivers; null until the list was loaded once. */
    val caregivers: List<LinkedPerson>? = null,
    val code: PairingCode? = null,
    /** True after a code ran out without being used. */
    val hasCodeExpired: Boolean = false,
    /** Name of the caregiver who has just used the code. */
    val justConnected: String? = null,
    val isRequestingCode: Boolean = false,
    val listFailure: ApiFailure? = null,
    val codeFailure: ApiFailure? = null,
) {
    val isFull: Boolean
        get() = caregivers != null && caregivers.size >= PairingLimits.MAX_CAREGIVERS

    /** A code is offered only once the list is known, so that a new caregiver can be noticed. */
    val canRequestCode: Boolean
        get() = caregivers != null && !isFull && !isRequestingCode
}

/** The elder's side of pairing (FR-1.2, FR-1.4). */
class FamilyViewModel(
    private val repository: PairingRepository,
    baseline: Flow<Baseline?>,
    heartbeat: Flow<HeartbeatState>,
    rules: CheckInRules = CheckInRules(),
    /** Whether the family sees when the elder was last active. */
    val sharing: StateFlow<SharingState>,
    private val changeSharing: (Boolean) -> Unit,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _state = MutableStateFlow(FamilyUiState())
    val state: StateFlow<FamilyUiState> = _state.asStateFlow()

    /** What was last reported to the backend; null until it is known. */
    val checkInStatus: StateFlow<CheckInStatus?> =
        combine(baseline, heartbeat, repository.session) { latestBaseline, heartbeatState, session ->
            CheckInStatus.of(latestBaseline, heartbeatState, session?.profileId, now().toEpochMilli(), rules)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    /** Keeps the list up to date until cancelled; run it only while the screen is visible. */
    suspend fun keepUpToDate() {
        while (true) {
            refresh()
            if (_state.value.code == null) {
                // This is the main page, so it may stay open for long: ask often only while a code is shown.
                withTimeoutOrNull(IDLE_REFRESH_INTERVAL_MILLIS) { _state.first { it.code != null } }
            } else {
                delay(CODE_REFRESH_INTERVAL_MILLIS)
            }
        }
    }

    suspend fun refresh() {
        val result = repository.listPairings()
        _state.update { current ->
            when (result) {
                is ApiResult.Failure -> if (result.reason == ApiFailure.Unauthorized) {
                    // The registration is gone, and with it the list and any code on screen.
                    FamilyUiState(listFailure = result.reason)
                } else {
                    current.copy(listFailure = result.reason)
                }
                is ApiResult.Success -> current.withCaregivers(result.value)
            }.withoutExpiredCode()
        }
    }

    /** Takes effect on this phone at once; the backend follows when there is a network (FR-9.4). */
    fun onSharingChange(isOn: Boolean) = changeSharing(isOn)

    fun requestCode() {
        if (!_state.value.canRequestCode) return
        _state.update {
            it.copy(isRequestingCode = true, codeFailure = null, justConnected = null, hasCodeExpired = false)
        }
        viewModelScope.launch {
            val result = repository.createPairingCode()
            _state.update { current ->
                when (result) {
                    is ApiResult.Failure -> current.copy(isRequestingCode = false, codeFailure = result.reason)
                    is ApiResult.Success -> current.copy(isRequestingCode = false, code = result.value)
                }
            }
        }
    }

    /** A caregiver who was not in the list before has used the code, so the code is gone. */
    private fun FamilyUiState.withCaregivers(latest: List<LinkedPerson>): FamilyUiState {
        val knownIds = caregivers.orEmpty().map { it.pairingId }.toSet()
        val added = if (caregivers == null) null else latest.lastOrNull { it.pairingId !in knownIds }
        return copy(
            caregivers = latest,
            listFailure = null,
            code = if (added == null) code else null,
            justConnected = added?.displayName ?: justConnected,
        )
    }

    private fun FamilyUiState.withoutExpiredCode(): FamilyUiState =
        if (code != null && code.isExpiredAt(now())) copy(code = null, hasCodeExpired = true) else this

    private companion object {
        const val CODE_REFRESH_INTERVAL_MILLIS = 5_000L
        const val IDLE_REFRESH_INTERVAL_MILLIS = 30_000L
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }

    class Factory(private val container: AppContainer, private val appContext: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(FamilyViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return FamilyViewModel(
                repository = container.pairingRepository,
                baseline = container.database.baselineDao().observe(),
                heartbeat = container.heartbeatStore.state,
                rules = container.checkInRules,
                sharing = container.sharingStore.state,
                changeSharing = { isOn ->
                    container.sharingStore.setSharing(isOn)
                    LastActiveWorker.syncNow(appContext)
                },
            ) as T
        }
    }
}
