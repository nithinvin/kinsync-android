package com.kinsync.android

import android.content.Context
import com.kinsync.android.alerts.AlertNotifier
import com.kinsync.android.alerts.FirebasePushToken
import com.kinsync.android.alerts.PushTokenSender
import com.kinsync.android.baseline.BaselineUpdater
import com.kinsync.android.consent.ConsentManager
import com.kinsync.android.consent.SharedPreferencesConsentManager
import com.kinsync.android.data.AppDatabase
import com.kinsync.android.heartbeat.ActivityReporter
import com.kinsync.android.heartbeat.CheckInRules
import com.kinsync.android.heartbeat.HeartbeatSender
import com.kinsync.android.heartbeat.HeartbeatStore
import com.kinsync.android.heartbeat.Nudge
import com.kinsync.android.heartbeat.SharedPreferencesHeartbeatStore
import com.kinsync.android.heartbeat.SystemNudgeAlarm
import com.kinsync.android.heartbeat.SystemNudgeNotifier
import com.kinsync.android.lastactive.LastActiveSender
import com.kinsync.android.lastactive.LastPhoneUse
import com.kinsync.android.lastactive.PhoneInUse
import com.kinsync.android.lastactive.SharedPreferencesSharingStore
import com.kinsync.android.lastactive.SharingStore
import com.kinsync.android.network.BackendConfig
import com.kinsync.android.network.HealthApiClient
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.EncryptedSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.usage.AppUsageCollector
import com.kinsync.android.usage.SharedPreferencesAppUsageCursorStore
import com.kinsync.android.usage.UsageStatsManagerEventSource
import com.kinsync.android.vacation.VacationPlanner
import kotlinx.coroutines.flow.first

/**
 * Minimal manual dependency container (no DI framework yet, per CONSTITUTION.md §VII).
 */
interface AppContainer {
    val database: AppDatabase
    val consentManager: ConsentManager
    val healthApiClient: HealthApiClient
    val pairingRepository: PairingRepository
    val heartbeatStore: HeartbeatStore
    val checkInRules: CheckInRules
    val heartbeatSender: HeartbeatSender
    val activityReporter: ActivityReporter
    val sharingStore: SharingStore
    val lastActiveSender: LastActiveSender
    val nudge: Nudge
    val alertNotifier: AlertNotifier
    val pushTokenSender: PushTokenSender
    val appUsageCollector: AppUsageCollector
    val baselineUpdater: BaselineUpdater
    val vacationPlanner: VacationPlanner
}

class DefaultAppContainer(private val appContext: Context) : AppContainer {
    override val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    override val consentManager: ConsentManager by lazy {
        SharedPreferencesConsentManager(appContext)
    }

    override val healthApiClient: HealthApiClient by lazy {
        HealthApiClient(BackendConfig.requireHttps(BuildConfig.KINSYNC_BASE_URL))
    }

    override val pairingRepository: PairingRepository by lazy {
        PairingRepository(
            apiClient = KinSyncApiClient(BackendConfig.requireHttps(BuildConfig.KINSYNC_BASE_URL)),
            sessionStore = EncryptedSessionStore(appContext),
        )
    }

    override val heartbeatStore: HeartbeatStore by lazy {
        SharedPreferencesHeartbeatStore(appContext)
    }

    override val checkInRules = CheckInRules(testWindowMinutes = BuildConfig.KINSYNC_TEST_WINDOW_MINUTES)

    override val heartbeatSender: HeartbeatSender by lazy {
        HeartbeatSender(
            repository = pairingRepository,
            store = heartbeatStore,
            usualDay = { database.baselineDao().observe().first()?.usualDay },
            vacations = { database.vacationDao().observeAll().first() },
            mayCollect = { consentManager.currentState().canCollect },
            rules = checkInRules,
        )
    }

    override val activityReporter: ActivityReporter by lazy {
        ActivityReporter(appContext, heartbeatSender)
    }

    override val sharingStore: SharingStore by lazy {
        SharedPreferencesSharingStore(appContext)
    }

    override val lastActiveSender: LastActiveSender by lazy {
        LastActiveSender(
            repository = pairingRepository,
            store = sharingStore,
            lastPhoneUse = LastPhoneUse(database.unlockEventDao(), isInUse = { PhoneInUse.isInUse(appContext) })::at,
            mayCollect = { consentManager.currentState().canCollect },
        )
    }

    override val nudge: Nudge by lazy {
        Nudge(
            repository = pairingRepository,
            store = heartbeatStore,
            usualDay = { database.baselineDao().observe().first()?.usualDay },
            vacations = { database.vacationDao().observeAll().first() },
            mayCollect = { consentManager.currentState().canCollect },
            rules = checkInRules,
            alarm = SystemNudgeAlarm(appContext),
            notifier = SystemNudgeNotifier(appContext),
        )
    }

    override val alertNotifier: AlertNotifier by lazy {
        AlertNotifier(appContext)
    }

    override val pushTokenSender: PushTokenSender by lazy {
        PushTokenSender(
            repository = pairingRepository,
            currentToken = FirebasePushToken::current,
            mayCollect = { consentManager.currentState().canCollect },
        )
    }

    override val appUsageCollector: AppUsageCollector by lazy {
        AppUsageCollector(
            eventSource = UsageStatsManagerEventSource(appContext),
            dao = database.appUsageIntervalDao(),
            cursorStore = SharedPreferencesAppUsageCursorStore(appContext),
        )
    }

    override val baselineUpdater: BaselineUpdater by lazy {
        BaselineUpdater(
            unlockEventDao = database.unlockEventDao(),
            appUsageIntervalDao = database.appUsageIntervalDao(),
            vacationDao = database.vacationDao(),
            baselineDao = database.baselineDao(),
        )
    }

    override val vacationPlanner: VacationPlanner by lazy {
        VacationPlanner(
            dao = database.vacationDao(),
            reportChange = activityReporter::reportVacationChange,
        )
    }
}
