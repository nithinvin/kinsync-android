package com.kinsync.android.heartbeat

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import java.time.Instant

/**
 * WorkManager is not enough here: a phone that lies still delays its jobs, by hours at night.
 *
 * Exact alarms need no extra permission, because onboarding exempts KinSync from battery
 * optimization. Without the exemption the alarm still comes, but Android may delay it.
 */
class SystemNudgeAlarm(private val appContext: Context) : NudgeAlarm {
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    override fun set(at: Instant) {
        val intent = NudgeReceiver.checkIntent(appContext)
        val mayBeExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (mayBeExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        }
    }

    override fun cancel() {
        alarmManager.cancel(NudgeReceiver.checkIntent(appContext))
    }
}
