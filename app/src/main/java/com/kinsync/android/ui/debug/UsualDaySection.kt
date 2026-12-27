package com.kinsync.android.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.baseline.ActiveHourRanges
import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.ElderDay
import com.kinsync.android.baseline.UsualDayCalculator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** What KinSync has learned about the elder's usual day, or how far it has got (FR-3.2). */
@Composable
internal fun UsualDaySection(baseline: Baseline?) {
    Column(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        usualDayLines(baseline).forEach { line -> Text(line, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun usualDayLines(baseline: Baseline?): List<String> {
    if (baseline == null) return listOf(stringResource(R.string.usual_day_not_calculated))
    val usualDay = baseline.usualDay ?: return listOf(
        stringResource(R.string.usual_day_learning, baseline.usableDayCount, UsualDayCalculator.MIN_DAYS),
    )
    return listOfNotNull(
        stringResource(
            R.string.usual_day_first_unlock,
            clockText(usualDay.firstUnlockMinute),
            clockText(usualDay.windowStartMinute),
            clockText(usualDay.windowEndMinute),
        ),
        stringResource(R.string.usual_day_unlock_count, usualDay.unlockCount),
        usualDay.activeHours.takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.usual_day_active_hours, activeHoursText(it)) },
        stringResource(
            R.string.usual_day_basis,
            baseline.usableDayCount,
            Instant.ofEpochMilli(baseline.computedAtEpochMillis).atZone(ZoneId.systemDefault()).format(DATE_TIME_FORMAT),
        ),
    )
}

private fun clockText(minuteOfDay: Int): String = ElderDay.clockTime(minuteOfDay).format(CLOCK_FORMAT)

@Composable
private fun activeHoursText(activeHours: Set<Int>): String =
    ActiveHourRanges.of(activeHours)
        .map { stringResource(R.string.usual_day_hour_range, it.startHour, it.endHour) }
        .joinToString()
