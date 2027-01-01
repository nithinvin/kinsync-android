package com.kinsync.android.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.heartbeat.NudgePhase
import com.kinsync.android.ui.common.TitledCard

/**
 * The same question as the notification, for an elder who is already in the app (FR-4.2).
 * Shows nothing while there is no question.
 */
@Composable
fun NudgeCard(phase: NudgePhase, onConfirmOk: () -> Unit) {
    if (phase == NudgePhase.NONE) return
    val isMissed = phase == NudgePhase.MISSED
    TitledCard(stringResource(if (isMissed) R.string.nudge_missed_title else R.string.nudge_title)) {
        Text(
            stringResource(if (isMissed) R.string.nudge_missed_body else R.string.nudge_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onConfirmOk, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.nudge_confirm))
        }
    }
    Spacer(Modifier.height(16.dp))
}
