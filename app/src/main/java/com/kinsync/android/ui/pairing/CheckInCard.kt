package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.baseline.UsualDayCalculator
import com.kinsync.android.heartbeat.CheckInStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Shows the elder what was sent last, or why nothing is sent (FR-2.5, FR-3.2). */
@Composable
fun CheckInCard(status: CheckInStatus, zoneId: ZoneId) {
    val text = when (status) {
        is CheckInStatus.Learning ->
            stringResource(R.string.check_in_learning, status.usableDayCount, UsualDayCalculator.MIN_DAYS)
        CheckInStatus.WaitingForActivity -> stringResource(R.string.check_in_waiting)
        CheckInStatus.NotDelivered -> stringResource(R.string.check_in_not_delivered)
        is CheckInStatus.Delivered -> stringResource(
            R.string.check_in_delivered,
            dayAndTime(status.activityEpochMillis, zoneId),
            dayAndTime(status.deadlineEpochMillis, zoneId),
        )
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.check_in_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** For example "Monday, 07:05"; the two times are never more than three days apart. */
private fun dayAndTime(epochMillis: Long, zoneId: ZoneId): String =
    Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(DateTimeFormatter.ofPattern("EEEE, HH:mm"))
