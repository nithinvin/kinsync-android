package com.kinsync.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kinsync.android.R
import com.kinsync.android.charging.ChargingEventType

@Composable
fun chargingText(eventType: ChargingEventType): String = when (eventType) {
    ChargingEventType.STARTED -> stringResource(R.string.charging_started)
    ChargingEventType.STOPPED -> stringResource(R.string.charging_stopped)
}
