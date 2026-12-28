package com.kinsync.android.collector

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kinsync.android.KinSyncApplication

/**
 * Restarts monitoring after reboot, but only if the elder finished onboarding and agreed to the
 * current consent text (FR-2.4, FR-7.1).
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val container = (context.applicationContext as KinSyncApplication).container
        if (container.consentManager.currentState().canCollect) {
            MonitoringService.start(context, wasUnlockedAfterBoot = isUnlockedByPerson(context))
        }
    }

    /**
     * Android tells apps about a reboot only after the first unlock, so KinSync cannot see that
     * unlock itself. A phone with a PIN, pattern or password that is not locked now was unlocked by
     * a person. A phone without one, or one that Android restarted by itself, proves nothing.
     */
    private fun isUnlockedByPerson(context: Context): Boolean {
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        return keyguardManager.isDeviceSecure && !keyguardManager.isDeviceLocked
    }
}
