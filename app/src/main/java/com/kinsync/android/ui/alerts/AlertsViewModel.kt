package com.kinsync.android.ui.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.AppContainer
import com.kinsync.android.alerts.FamilyAlerts
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.PairingRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AlertsUiState(
    /** Null until the alerts were loaded once. */
    val alerts: FamilyAlerts? = null,
    /** True if the latest try to load failed, so that the list may be out of date. */
    val isOutdated: Boolean = false,
    /** The alert that is being resolved right now. */
    val resolvingId: String? = null,
    val resolveFailure: ApiFailure? = null,
)

/** The caregiver's alerts (FR-4.6, FR-6.3). */
class AlertsViewModel(
    private val repository: PairingRepository,
    /** Called with the ids of resolved alerts, whose notifications are no longer needed. */
    private val onResolved: (List<String>) -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(AlertsUiState())
    val state: StateFlow<AlertsUiState> = _state.asStateFlow()

    /** One call at a time, so that an older answer never replaces a newer one. */
    private val calls = Mutex()

    /** Keeps the list up to date until cancelled; run it only while the screen is visible. */
    suspend fun keepUpToDate() {
        while (true) {
            refresh()
            delay(REFRESH_INTERVAL_MILLIS)
        }
    }

    suspend fun refresh() = calls.withLock { load() }

    fun resolve(alertId: String) {
        if (_state.value.resolvingId != null) return
        _state.update { it.copy(resolvingId = alertId, resolveFailure = null) }
        viewModelScope.launch {
            calls.withLock {
                val result = repository.resolveAlert(alertId)
                load()
                // "Not found" means that the elder has left KinSync, and the alert with them.
                val failure = (result as? ApiResult.Failure)?.reason.takeIf { it != ApiFailure.NotFound }
                _state.update { it.copy(resolvingId = null, resolveFailure = failure) }
            }
        }
    }

    private suspend fun load() {
        when (val result = repository.listAlerts()) {
            is ApiResult.Failure -> _state.update { it.copy(isOutdated = true) }
            is ApiResult.Success -> {
                _state.update { it.copy(alerts = result.value, isOutdated = false) }
                onResolved(result.value.resolved.map { it.id })
            }
        }
    }

    private companion object {
        const val REFRESH_INTERVAL_MILLIS = 15_000L
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AlertsViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return AlertsViewModel(container.pairingRepository, container.alertNotifier::cancel) as T
        }
    }
}
