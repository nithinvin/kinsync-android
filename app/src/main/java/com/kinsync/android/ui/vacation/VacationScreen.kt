package com.kinsync.android.ui.vacation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.vacation.VacationPeriod
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The elder turns vacation mode on, changes it or ends it (FR-4.7). */
@Composable
fun VacationScreen(viewModel: VacationViewModel, isTestTiming: Boolean) {
    val state by viewModel.state.collectAsState()
    VacationContent(
        state = state,
        onMoveFirstDay = viewModel::moveFirstDay,
        onMoveLastDay = viewModel::moveLastDay,
        onSave = viewModel::save,
        onEnd = viewModel::end,
        isTestTiming = isTestTiming,
    )
}

/** Stateless screen content, so it can be shown in tests without a database. */
@Composable
fun VacationContent(
    state: VacationUiState?,
    onMoveFirstDay: (Long) -> Unit,
    onMoveLastDay: (Long) -> Unit,
    onSave: () -> Unit,
    onEnd: () -> Unit,
    isTestTiming: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(stringResource(R.string.vacation_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        if (state == null) {
            Text(stringResource(R.string.vacation_loading), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
        StatusCard(state)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.vacation_explanation), style = MaterialTheme.typography.bodyLarge)
        if (isTestTiming) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.check_in_test_timing), style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(16.dp))
        DateCards(state, onMoveFirstDay, onMoveLastDay)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(
                    when {
                        state.isSaving -> R.string.pairing_please_wait
                        state.current.period == null -> R.string.vacation_turn_on
                        else -> R.string.vacation_save_dates
                    },
                ),
            )
        }
        if (state.canEnd) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onEnd, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (state.current.isOn) R.string.vacation_end else R.string.vacation_cancel))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.vacation_privacy), style = MaterialTheme.typography.bodyMedium)
    }
}

/** What is saved now, and whether it already counts for the family. Read aloud when it changes. */
@Composable
private fun StatusCard(state: VacationUiState) {
    Card(modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(vacationStatusText(state.current), style = MaterialTheme.typography.titleLarge)
            val note = when {
                state.isSaving -> null
                state.delivery == DeadlineDelivery.WAITING -> R.string.vacation_not_delivered
                state.delivery == DeadlineDelivery.NOT_PROTECTED -> R.string.vacation_not_protected
                else -> null
            }
            if (note != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(note),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DateCards(state: VacationUiState, onMoveFirstDay: (Long) -> Unit, onMoveLastDay: (Long) -> Unit) {
    val draft = state.draft
    DateCard(
        title = R.string.vacation_first_day,
        day = draft.firstDay,
        canMoveBack = !state.isSaving && draft.canMoveFirstDayBack,
        canMoveOn = !state.isSaving && draft.canMoveFirstDayOn,
        onMove = onMoveFirstDay,
    )
    Spacer(Modifier.height(12.dp))
    DateCard(
        title = R.string.vacation_last_day,
        day = draft.lastDay,
        canMoveBack = !state.isSaving && draft.canMoveLastDayBack,
        canMoveOn = !state.isSaving && draft.canMoveLastDayOn,
        onMove = onMoveLastDay,
    )
    Spacer(Modifier.height(12.dp))
    Text(
        pluralStringResource(R.plurals.vacation_length, draft.dayCount, draft.dayCount, VacationPeriod.MAX_DAYS),
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** Two large buttons instead of a calendar, whose small numbers are hard to read and to hit (NFR-6). */
@Composable
private fun DateCard(
    @StringRes title: Int,
    day: LocalDate,
    canMoveBack: Boolean,
    canMoveOn: Boolean,
    onMove: (Long) -> Unit,
) {
    val name = stringResource(title)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                vacationDateText(day),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MoveButton(R.string.vacation_day_earlier, name, canMoveBack, Modifier.weight(1f)) { onMove(-1) }
                MoveButton(R.string.vacation_day_later, name, canMoveOn, Modifier.weight(1f)) { onMove(1) }
            }
        }
    }
}

@Composable
private fun MoveButton(
    @StringRes label: Int,
    dateName: String,
    isEnabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val text = stringResource(label)
    // The same two buttons appear twice, so a screen reader also says which date they change.
    val description = stringResource(R.string.vacation_move_description, dateName, text)
    OutlinedButton(
        onClick = onClick,
        enabled = isEnabled,
        modifier = modifier.semantics { contentDescription = description },
    ) {
        Text(text)
    }
}

/** Also shown on the main screen. */
@Composable
fun vacationStatusText(current: CurrentVacation): String {
    val period = current.period
    return when {
        period == null -> stringResource(R.string.vacation_off)
        current.isLastDay -> stringResource(R.string.vacation_last_day_today)
        current.isOn -> stringResource(R.string.vacation_on, vacationDateText(period.lastDay))
        else -> stringResource(
            R.string.vacation_planned,
            vacationDateText(period.firstDay),
            vacationDateText(period.lastDay),
        )
    }
}

/** For example "Thursday, 21 January". */
internal fun vacationDateText(day: LocalDate): String = day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
