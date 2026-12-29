package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kinsync.android.R
import com.kinsync.android.ui.alerts.AlertPermissionCard
import com.kinsync.android.ui.alerts.AlertsSection
import com.kinsync.android.ui.alerts.AlertsViewModel
import com.kinsync.android.ui.alerts.ResolvedAlerts

/** The caregiver's main screen: alerts, the connected elders and a field for a pairing code. */
@Composable
fun CaregiverScreen(viewModel: CaregiverViewModel, alertsViewModel: AlertsViewModel, canNotify: () -> Boolean) {
    val state by viewModel.state.collectAsState()
    val alertsState by alertsViewModel.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.refresh() }
    }
    CaregiverContent(
        state = state,
        onCodeChange = viewModel::onCodeChange,
        onRedeem = viewModel::redeem,
        onRetry = viewModel::refresh,
        alerts = {
            AlertPermissionCard(canNotify)
            AlertsSection(alertsViewModel)
        },
        resolvedAlerts = { ResolvedAlerts(alertsState.alerts?.resolved.orEmpty()) },
    )
}

@Composable
fun CaregiverContent(
    state: CaregiverUiState,
    onCodeChange: (String) -> Unit,
    onRedeem: () -> Unit,
    onRetry: () -> Unit,
    alerts: @Composable () -> Unit = {},
    resolvedAlerts: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(stringResource(R.string.caregiver_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        alerts()
        PeopleCard(
            title = stringResource(R.string.caregiver_connected_title),
            emptyText = stringResource(R.string.caregiver_connected_none),
            people = state.elders,
            failure = state.listFailure,
        )
        if (state.listFailure != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pairing_try_again))
            }
        }
        if (state.justConnected != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.caregiver_just_connected, state.justConnected),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.caregiver_code_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.caregiver_code_body), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.code,
            onValueChange = onCodeChange,
            label = { Text(stringResource(R.string.caregiver_code_label)) },
            textStyle = MaterialTheme.typography.headlineMedium,
            singleLine = true,
            enabled = !state.isRedeeming,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onRedeem() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRedeem, enabled = state.canRedeem, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(if (state.isRedeeming) R.string.pairing_please_wait else R.string.caregiver_connect),
            )
        }
        if (state.redeemFailure != null) {
            Spacer(Modifier.height(16.dp))
            FailureText(
                state.redeemFailure,
                notFoundText = stringResource(R.string.caregiver_code_wrong),
                conflictText = stringResource(R.string.caregiver_elder_full),
            )
        }
        Spacer(Modifier.height(24.dp))
        resolvedAlerts()
    }
}
