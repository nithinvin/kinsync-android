package com.kinsync.android.ui.home

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.heartbeat.NudgePhase
import com.kinsync.android.ui.common.AppPage
import com.kinsync.android.ui.common.TitledCard
import com.kinsync.android.ui.vacation.CurrentVacation
import com.kinsync.android.ui.vacation.vacationStatusText

/**
 * The elder's main page. An open question comes first, then a vacation that changes how KinSync
 * works, then the family.
 */
@Composable
fun ElderHome(
    nudgePhase: NudgePhase,
    onConfirmOk: () -> Unit,
    vacation: CurrentVacation?,
    onOpenVacation: () -> Unit,
    family: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(nudgePhase, vacation?.period) {
        // Both cards appear at the top, where an elder who has scrolled down would miss them.
        if (nudgePhase != NudgePhase.NONE || vacation?.period != null) scrollState.scrollTo(0)
    }
    AppPage(scrollState) {
        NudgeCard(nudgePhase, onConfirmOk)
        if (vacation?.period != null) {
            TitledCard(stringResource(R.string.vacation_title)) {
                Text(vacationStatusText(vacation), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenVacation, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.vacation_open_change))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        family()
    }
}

/** The ways from the main page to everything else the elder can open. */
@Composable
fun ElderMenu(
    onOpenSummary: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenVacation: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    MenuButton(stringResource(R.string.summary_title), onOpenSummary)
    MenuButton(stringResource(R.string.home_open_timeline), onOpenTimeline)
    MenuButton(stringResource(R.string.vacation_title), onOpenVacation)
    MenuButton(stringResource(R.string.home_open_details), onOpenDetails)
}

@Composable
private fun MenuButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text)
    }
}
