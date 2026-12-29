package com.kinsync.android.charging

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/**
 * Notices when charging starts and stops (FR-2.8). Must be registered dynamically: since API 26
 * Android does not deliver these broadcasts to receivers in the manifest.
 */
class ChargingEventReceiver(
    private val onEvent: (ChargingEventType, Long) -> Unit,
) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val eventType = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> ChargingEventType.STARTED
            Intent.ACTION_POWER_DISCONNECTED -> ChargingEventType.STOPPED
            else -> return
        }
        onEvent(eventType, System.currentTimeMillis())
    }

    companion object {
        fun intentFilter(): IntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
    }
}
