package com.kinsync.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.kinsync.android.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** For example "today at 14:10", "yesterday at 21:30" or "on Mon 4 Jan at 08:12". */
@Composable
fun dayAndTimeText(time: Instant, now: Instant, zoneId: ZoneId): String {
    val local = time.atZone(zoneId)
    val today = now.atZone(zoneId).toLocalDate()
    val clockTime = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (local.toLocalDate()) {
        today -> stringResource(R.string.time_today, clockTime)
        today.minusDays(1) -> stringResource(R.string.time_yesterday, clockTime)
        else -> stringResource(
            R.string.time_on_day,
            local.format(DateTimeFormatter.ofPattern("EEE d MMM")),
            clockTime,
        )
    }
}
