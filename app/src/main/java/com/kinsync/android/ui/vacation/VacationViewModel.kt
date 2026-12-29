package com.kinsync.android.ui.vacation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.AppContainer
import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.heartbeat.CheckInRules
import com.kinsync.android.heartbeat.CheckInStatus
import com.kinsync.android.heartbeat.HeartbeatState
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.ui.common.minuteTicks
import com.kinsync.android.vacation.VacationDao
import com.kinsync.android.vacation.VacationDraft
import com.kinsync.android.vacation.VacationPeriod
import com.kinsync.android.vacation.VacationPlanner
import com.kinsync.android.vacation.currentOn
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The vacation that is on or planned, as seen on the elder's day [today]. */
data class CurrentVacation(val today: LocalDate, val period: VacationPeriod?) {
    val isOn: Boolean
        get() = period != null && today in period

    /** From tomorrow the usual window applies again, so there is nothing left to end. */
    val isLastDay: Boolean
        get() = period?.lastDay == today
}

/** Also follows the clock, because a vacation starts and ends by itself. */
fun observeCurrentVacation(dao: VacationDao, clock: () -> Clock = Clock::systemDefaultZone): Flow<CurrentVacation> =
    combine(dao.observeAll(), minuteTicks { clock().millis() }) { periods, nowEpochMillis ->
        val today = ElderDay.dateOf(nowEpochMillis, clock().zone)
        CurrentVacation(today, periods.currentOn(today))
    }.distinctUntilChanged()

/** Whether the backend knows the latest deadline. */
enum class DeadlineDelivery {
    /** No family is connected, or the usual day is not known yet: the family is never told anything. */
    NOT_PROTECTED,
    WAITING,
    UP_TO_DATE,
}

data class VacationUiState(
    val current: CurrentVacation,
    val draft: VacationDraft,
    val delivery: DeadlineDelivery,
    val isSaving: Boolean = false,
) {
    val canSave: Boolean
        get() = !isSaving && (current.period == null || hasNewDates)

    val canEnd: Boolean
        get() = !isSaving && current.period != null && !current.isLastDay

    private val hasNewDates: Boolean
        get() = draft.firstDay != current.period?.firstDay || draft.lastDay != current.period.lastDay
}

class VacationViewModel(
    vacation: Flow<CurrentVacation>,
    baseline: Flow<Baseline?>,
    heartbeat: Flow<HeartbeatState>,
    session: Flow<DeviceSession?>,
    private val planner: VacationPlanner,
    private val rules: CheckInRules,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    /** Dates that the elder has changed but not saved. */
    private val editedDraft = MutableStateFlow<VacationDraft?>(null)
    private val isSaving = MutableStateFlow(false)

    private val delivery: Flow<DeadlineDelivery> =
        combine(baseline, heartbeat, session) { latestBaseline, heartbeatState, currentSession ->
            if (currentSession == null) {
                DeadlineDelivery.NOT_PROTECTED
            } else {
                deliveryOf(
                    CheckInStatus.of(latestBaseline, heartbeatState, currentSession.profileId, nowEpochMillis(), rules),
                )
            }
        }

    /** Null until the dates are read from the database. */
    val state: StateFlow<VacationUiState?> =
        combine(vacation, editedDraft, delivery, isSaving) { current, edited, latestDelivery, saving ->
            VacationUiState(
                current = current,
                draft = edited?.on(current.today) ?: VacationDraft.of(current.period, current.today),
                delivery = latestDelivery,
                isSaving = saving,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    fun moveFirstDay(days: Long) {
        editedDraft.value = state.value?.draft?.moveFirstDay(days)
    }

    fun moveLastDay(days: Long) {
        editedDraft.value = state.value?.draft?.moveLastDay(days)
    }

    fun save() {
        val latest = state.value ?: return
        if (latest.canSave) change { planner.save(latest.draft) }
    }

    fun end() {
        if (state.value?.canEnd == true) change { planner.end() }
    }

    private fun change(block: suspend () -> Unit) {
        if (!isSaving.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            // Leaving the screen must not stop a change halfway, before a later retry is arranged.
            withContext(NonCancellable) { block() }
            editedDraft.value = null
            isSaving.value = false
        }
    }

    private fun deliveryOf(status: CheckInStatus): DeadlineDelivery = when (status) {
        is CheckInStatus.Learning -> DeadlineDelivery.NOT_PROTECTED
        CheckInStatus.NotDelivered -> DeadlineDelivery.WAITING
        CheckInStatus.WaitingForActivity,
        is CheckInStatus.Overdue,
        is CheckInStatus.Delivered,
        -> DeadlineDelivery.UP_TO_DATE
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(VacationViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return VacationViewModel(
                vacation = observeCurrentVacation(container.database.vacationDao()),
                baseline = container.database.baselineDao().observe(),
                heartbeat = container.heartbeatStore.state,
                session = container.pairingRepository.session,
                planner = container.vacationPlanner,
                rules = container.checkInRules,
            ) as T
        }
    }
}
