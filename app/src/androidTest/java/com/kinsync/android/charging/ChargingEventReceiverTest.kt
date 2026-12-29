package com.kinsync.android.charging

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChargingEventReceiverTest {

    private val received = mutableListOf<ChargingEventType>()
    private val receiver = ChargingEventReceiver { eventType, _ -> received += eventType }

    private fun receive(action: String?) =
        receiver.onReceive(ApplicationProvider.getApplicationContext<Context>(), Intent(action))

    @Test
    fun powerConnectedAndDisconnected_areReported() {
        receive(Intent.ACTION_POWER_CONNECTED)
        receive(Intent.ACTION_POWER_DISCONNECTED)

        assertEquals(listOf(ChargingEventType.STARTED, ChargingEventType.STOPPED), received)
    }

    @Test
    fun otherOrMissingActions_areIgnored() {
        receive(Intent.ACTION_BATTERY_LOW)
        receive(null)

        assertEquals(emptyList<ChargingEventType>(), received)
    }
}
