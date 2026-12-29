package com.kinsync.android.ui.debug

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.AppContainer
import com.kinsync.android.activityrecognition.ActivityTransitionRecord
import com.kinsync.android.activityrecognition.ActivityTransitionRecordDao
import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.BaselineDao
import com.kinsync.android.charging.ChargingEvent
import com.kinsync.android.charging.ChargingEventDao
import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventDao
import com.kinsync.android.network.HealthApiClient
import com.kinsync.android.network.HealthCheckResult
import com.kinsync.android.movement.LastMovedStatus
import com.kinsync.android.movement.MovementEventDao
import com.kinsync.android.movement.SignificantMotionDetector
import com.kinsync.android.permissions.UsageAccessPermission
import com.kinsync.android.ui.common.AppLabelResolver
import com.kinsync.android.ui.common.AppUsageRow
import com.kinsync.android.ui.common.PackageManagerAppLabelResolver
import com.kinsync.android.usage.AppUsageIntervalDao
import com.kinsync.android.usage.AppUsageTotals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class DebugViewModel(
    dao: UnlockEventDao,
    appUsageDao: AppUsageIntervalDao,
    movementDao: MovementEventDao,
    activityTransitionDao: ActivityTransitionRecordDao,
    baselineDao: BaselineDao,
    chargingDao: ChargingEventDao,
    private val healthApiClient: HealthApiClient,
    appLabelResolver: AppLabelResolver,
    /** Whether usage access is granted; read once when the screen opens. */
    val isUsageAccessGranted: Boolean,
    isMotionSensorAvailable: Boolean,
    zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

    val events: StateFlow<List<UnlockEvent>> = dao.observeRecentEvents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    private val today = LocalDate.now(zoneId)
    private val todayStartEpochMillis = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
    private val tomorrowStartEpochMillis = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

    /** Foreground time per app today, largest first. Only intervals already collected count. */
    val appUsageToday: StateFlow<List<AppUsageRow>> = appUsageDao
        .observeOverlapping(todayStartEpochMillis, tomorrowStartEpochMillis)
        .map { intervals ->
            AppUsageTotals.within(intervals, todayStartEpochMillis, tomorrowStartEpochMillis).map { total ->
                AppUsageRow(total.packageName, appLabelResolver.labelFor(total.packageName), total.totalMillis)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val lastMoved: StateFlow<LastMovedStatus> = movementDao.observeLatest()
        .map { latest -> LastMovedStatus.of(isMotionSensorAvailable, latest) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            LastMovedStatus.of(isMotionSensorAvailable, latest = null),
        )

    /** The newest activity transitions, newest first; the first one is the current activity. */
    val recentActivityTransitions: StateFlow<List<ActivityTransitionRecord>> = activityTransitionDao
        .observeRecent(RECENT_ACTIVITY_TRANSITIONS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    /** The usual day learned so far; null until it was calculated for the first time. */
    val baseline: StateFlow<Baseline?> = baselineDao.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    /** The newest charging events, newest first. */
    val recentCharging: StateFlow<List<ChargingEvent>> = chargingDao.observeRecent(RECENT_CHARGING_EVENTS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    private val _healthStatus = MutableStateFlow<HealthCheckResult?>(null)
    val healthStatus: StateFlow<HealthCheckResult?> = _healthStatus.asStateFlow()

    init {
        viewModelScope.launch {
            _healthStatus.value = healthApiClient.checkHealth()
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val RECENT_ACTIVITY_TRANSITIONS = 10
        const val RECENT_CHARGING_EVENTS = 10
    }

    class Factory(
        private val container: AppContainer,
        private val appContext: Context,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(DebugViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return DebugViewModel(
                dao = container.database.unlockEventDao(),
                appUsageDao = container.database.appUsageIntervalDao(),
                movementDao = container.database.movementEventDao(),
                activityTransitionDao = container.database.activityTransitionRecordDao(),
                baselineDao = container.database.baselineDao(),
                chargingDao = container.database.chargingEventDao(),
                healthApiClient = container.healthApiClient,
                appLabelResolver = PackageManagerAppLabelResolver(appContext),
                isUsageAccessGranted = UsageAccessPermission.isGranted(appContext),
                isMotionSensorAvailable = SignificantMotionDetector.isAvailable(appContext),
            ) as T
        }
    }
}
