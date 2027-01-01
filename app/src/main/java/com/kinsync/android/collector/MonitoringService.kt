package com.kinsync.android.collector

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kinsync.android.AppContainer
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.R
import com.kinsync.android.activityrecognition.ActivityTransitionRegistrar
import com.kinsync.android.alerts.FirebasePushToken
import com.kinsync.android.alerts.PushTokenWorker
import com.kinsync.android.baseline.BaselineWorker
import com.kinsync.android.charging.ChargingEvent
import com.kinsync.android.charging.ChargingEventReceiver
import com.kinsync.android.charging.ChargingEventType
import com.kinsync.android.heartbeat.HeartbeatWorker
import com.kinsync.android.lastactive.HourlyReportReceiver
import com.kinsync.android.movement.MovementEvent
import com.kinsync.android.movement.MovementEventDao
import com.kinsync.android.movement.SignificantMotionDetector
import com.kinsync.android.usage.AppUsageCollectionWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps [UnlockEventReceiver], [ChargingEventReceiver] and the
 * [SignificantMotionDetector] alive across app-process states so the
 * dead-man's-switch data (Phase-2+) is never missing a day (NFR-2). Runs as `specialUse` since no
 * standard foreground-service type covers passive wellbeing monitoring.
 *
 * Every path that starts monitoring (onboarding, app open, reboot, app update) goes through
 * [start], so starting the service also schedules the periodic app-usage collection and
 * the nightly baseline and the hourly last active time and registers for activity transitions, and
 * [stop] cancels all of them.
 */
class MonitoringService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var container: AppContainer
    private lateinit var dao: UnlockEventDao
    private lateinit var movementDao: MovementEventDao
    private lateinit var receiver: UnlockEventReceiver
    private lateinit var chargingReceiver: ChargingEventReceiver
    private lateinit var motionDetector: SignificantMotionDetector
    private var areReceiversRegistered = false
    private var isMotionDetectorStarted = false
    private var nudgeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as KinSyncApplication).container
        dao = container.database.unlockEventDao()
        movementDao = container.database.movementEventDao()
        receiver = UnlockEventReceiver(::recordEvent)
        chargingReceiver = ChargingEventReceiver(::recordCharging)
        motionDetector = SignificantMotionDetector(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        registerReceiversIfNeeded()
        startMotionDetectorIfNeeded()
        AppUsageCollectionWorker.schedule(this)
        BaselineWorker.schedule(this)
        HourlyReportReceiver.start(this)
        ActivityTransitionRegistrar(this).registerIfPermitted()
        if (container.heartbeatStore.state.value.pendingActivityEpochMillis != null) {
            HeartbeatWorker.enqueue(this)
        }
        watchCheckIns(wasUnlockedAfterBoot = intent?.getBooleanExtra(EXTRA_UNLOCKED_AFTER_BOOT, false) == true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (areReceiversRegistered) {
            unregisterReceiver(receiver)
            unregisterReceiver(chargingReceiver)
            areReceiversRegistered = false
        }
        motionDetector.stop()
        isMotionDetectorStarted = false
        serviceScope.cancel()
        super.onDestroy()
    }

    /** The first unlock after a reboot comes first, so that it can answer an open question. */
    private fun watchCheckIns(wasUnlockedAfterBoot: Boolean) {
        val bootReport = if (wasUnlockedAfterBoot) {
            val bootedAt = System.currentTimeMillis()
            serviceScope.launch { container.activityReporter.report(bootedAt) }
        } else {
            null
        }
        if (nudgeJob != null) {
            serviceScope.launch { container.nudge.update() }
            return
        }
        nudgeJob = serviceScope.launch {
            bootReport?.join()
            container.nudge.keepUpToDate()
        }
    }

    /**
     * All actions are protected: only Android itself may send them, so "exported" lets no other app
     * in. For the unlock, "not exported" would lose every unlock on Android 12 and older, where the
     * unlock is sent by System UI, which does not hold the permission that AndroidX then asks for.
     */
    private fun registerReceiversIfNeeded() {
        if (areReceiversRegistered) return
        ContextCompat.registerReceiver(
            this,
            receiver,
            UnlockEventReceiver.intentFilter(),
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            chargingReceiver,
            ChargingEventReceiver.intentFilter(),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        areReceiversRegistered = true
    }

    private fun startMotionDetectorIfNeeded() {
        if (isMotionDetectorStarted) return
        motionDetector.start(::recordMovement)
        isMotionDetectorStarted = true
    }

    /**
     * Movement is a Phase-2 signal, so it is recorded only under the current consent text. The
     * service can be restarted by Android (`START_STICKY`) without going through a consent check.
     */
    private fun recordMovement(timestampEpochMillis: Long) {
        if (!container.consentManager.currentState().canCollect) return
        serviceScope.launch {
            movementDao.insert(MovementEvent(timestampEpochMillis = timestampEpochMillis))
        }
    }

    /** Recorded only under the current consent text, like movement. It is no sign of a person (ADR-0007). */
    private fun recordCharging(eventType: ChargingEventType, timestampEpochMillis: Long) {
        if (!container.consentManager.currentState().canCollect) return
        serviceScope.launch {
            container.database.chargingEventDao().insert(
                ChargingEvent(eventType = eventType, timestampEpochMillis = timestampEpochMillis),
            )
        }
    }

    private fun recordEvent(eventType: UnlockEventType, timestampEpochMillis: Long) {
        serviceScope.launch {
            dao.insert(UnlockEvent(eventType = eventType, timestampEpochMillis = timestampEpochMillis))
            // Only an unlock is a sign of a person; the screen also turns on by itself (ADR-0007).
            if (eventType == UnlockEventType.USER_PRESENT) {
                container.activityReporter.report(timestampEpochMillis)
            }
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.monitoring_notification_channel_name),
            NotificationManager.IMPORTANCE_MIN,
        )
        manager.createNotificationChannel(channel)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.monitoring_notification_title))
            .setContentText(getString(R.string.monitoring_notification_body))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "kinsync_monitoring"
        private const val NOTIFICATION_ID = 1001

        private const val EXTRA_UNLOCKED_AFTER_BOOT = "unlocked_after_boot"

        /** [wasUnlockedAfterBoot]: a person has unlocked the phone since it was switched on. */
        fun start(context: Context, wasUnlockedAfterBoot: Boolean = false) {
            val intent = Intent(context, MonitoringService::class.java)
                .putExtra(EXTRA_UNLOCKED_AFTER_BOOT, wasUnlockedAfterBoot)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            AppUsageCollectionWorker.cancel(context)
            BaselineWorker.cancel(context)
            HeartbeatWorker.cancel(context)
            HourlyReportReceiver.stop(context)
            PushTokenWorker.cancel(context)
            FirebasePushToken.forget(context)
            (context.applicationContext as KinSyncApplication).container.nudge.cancel()
            ActivityTransitionRegistrar(context).unregister()
            context.stopService(Intent(context, MonitoringService::class.java))
        }
    }
}
