package com.kinsync.android.ui.alerts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kinsync.android.R
import com.kinsync.android.alerts.FamilyAlert
import com.kinsync.android.ui.pairing.FailureText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_RESOLVED_SHOWN = 5

/** The alerts at the top of the caregiver's screen. */
@Composable
fun AlertsSection(viewModel: AlertsViewModel) {
    val state by viewModel.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepUpToDate() }
    }
    AlertsContent(state = state, onResolve = viewModel::resolve)
}

@Composable
fun AlertsContent(state: AlertsUiState, onResolve: (String) -> Unit, zoneId: ZoneId = ZoneId.systemDefault()) {
    var confirmingId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = state.alerts?.open.orEmpty()

    Column(modifier = Modifier.fillMaxWidth()) {
        open.forEach { alert ->
            OpenAlertCard(
                alert = alert,
                zoneId = zoneId,
                isResolving = state.resolvingId == alert.id,
                canResolve = state.resolvingId == null,
                onResolve = { confirmingId = alert.id },
            )
            Spacer(Modifier.height(16.dp))
        }
        if (state.resolveFailure != null) {
            FailureText(state.resolveFailure)
            Spacer(Modifier.height(16.dp))
        }
        if (state.isOutdated) {
            Text(
                stringResource(R.string.alerts_outdated),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(16.dp))
        } else if (state.alerts != null && open.isEmpty()) {
            Text(stringResource(R.string.alerts_none), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
        }
    }

    // An alert that someone else resolves meanwhile closes the question as well.
    open.firstOrNull { it.id == confirmingId }?.let { alert ->
        ResolveDialog(
            elderName = alert.elderName,
            onConfirm = {
                confirmingId = null
                onResolve(alert.id)
            },
            onDismiss = { confirmingId = null },
        )
    }
}

@Composable
private fun OpenAlertCard(
    alert: FamilyAlert,
    zoneId: ZoneId,
    isResolving: Boolean,
    canResolve: Boolean,
    onResolve: () -> Unit,
) {
    val hasResumed = alert.activityResumedAt != null
    val containerColor = if (hasResumed) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = containerColor)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(
                    if (hasResumed) R.string.alert_resumed_title else R.string.alert_open_title,
                    alert.elderName,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (alert.activityResumedAt != null) {
                    stringResource(
                        R.string.alert_resumed_body,
                        dateAndTime(alert.createdAt, zoneId),
                        dateAndTime(alert.activityResumedAt, zoneId),
                    )
                } else {
                    stringResource(R.string.alert_open_body, dateAndTime(alert.createdAt, zoneId))
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onResolve, enabled = canResolve, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (isResolving) R.string.pairing_please_wait else R.string.alert_resolve))
            }
        }
    }
}

/** Asked every time, because resolving counts for the whole family and cannot be undone. */
@Composable
private fun ResolveDialog(elderName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alert_resolve_question, elderName)) },
        text = {
            Text(
                stringResource(R.string.alert_resolve_explanation, elderName),
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.alert_resolve_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_resolve_cancel)) }
        },
    )
}

/** The latest resolved alerts, so that the family can see who took care. */
@Composable
fun ResolvedAlerts(alerts: List<FamilyAlert>, zoneId: ZoneId = ZoneId.systemDefault()) {
    if (alerts.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.alerts_resolved_title), style = MaterialTheme.typography.titleLarge)
        alerts.take(MAX_RESOLVED_SHOWN).forEach { alert ->
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.alert_resolved_line, alert.elderName, dateAndTime(alert.createdAt, zoneId)),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (alert.resolvedAt != null) {
                val resolvedAt = dateAndTime(alert.resolvedAt, zoneId)
                Text(
                    if (alert.resolvedBy != null) {
                        stringResource(R.string.alert_resolved_by, alert.resolvedBy, resolvedAt)
                    } else {
                        stringResource(R.string.alert_resolved_at, resolvedAt)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** For example "Thu 21 Jan, 08:45". */
private fun dateAndTime(time: Instant, zoneId: ZoneId): String =
    time.atZone(zoneId).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm"))
