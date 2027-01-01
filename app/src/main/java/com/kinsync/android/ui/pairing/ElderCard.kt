package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.pairing.LastActive
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.ui.common.dayAndTimeText
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Updates come about every hour, but Android may delay them while the phone lies still. */
private val LONG_WITHOUT_REPORT = Duration.ofHours(3)

/** One elder of a caregiver: when they were last active, and "Check now" (FR-9.2, FR-9.3). */
@Composable
fun ElderCard(elder: LinkedPerson, check: CheckState?, onCheck: () -> Unit, now: Instant, zoneId: ZoneId) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(elder.displayName, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            if (elder.lastActive == null) {
                Text(stringResource(R.string.last_active_none), style = MaterialTheme.typography.bodyLarge)
            } else {
                LastActiveTexts(elder.lastActive, now, zoneId)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onCheck,
                    enabled = check != CheckState.Asking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (check == CheckState.Asking) R.string.check_asking else R.string.check_now,
                        ),
                    )
                }
            }
            val isAboutNoTime = check is CheckState.NoAnswer && elder.lastActive == null
            if (check != null && check != CheckState.Asking && !isAboutNoTime) {
                Spacer(Modifier.height(8.dp))
                Text(
                    checkResultText(check),
                    style = MaterialTheme.typography.bodyLarge,
                    // Read out by TalkBack as soon as it appears.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun LastActiveTexts(lastActive: LastActive, now: Instant, zoneId: ZoneId) {
    Text(
        stringResource(R.string.last_active_at, dayAndTimeText(lastActive.at, now, zoneId)),
        style = MaterialTheme.typography.titleLarge,
    )
    Text(
        stringResource(R.string.last_active_reported, dayAndTimeText(lastActive.reportedAt, now, zoneId)),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (Duration.between(lastActive.reportedAt, now) > LONG_WITHOUT_REPORT) {
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.last_active_old_report), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun checkResultText(check: CheckState): String = when (check) {
    CheckState.Asking -> stringResource(R.string.check_asking)
    CheckState.Answered -> stringResource(R.string.check_answered)
    is CheckState.NoAnswer -> stringResource(R.string.check_no_answer)
    is CheckState.Failed -> when (val reason = check.reason) {
        is ApiFailure.TooManyRequests -> {
            val minutes = minutesRoundedUp(reason.retryAfterSeconds ?: 0)
            pluralStringResource(R.plurals.check_too_soon, minutes, minutes)
        }
        ApiFailure.Conflict, ApiFailure.NotFound -> stringResource(R.string.check_not_possible)
        else -> stringResource(R.string.check_failed)
    }
}
