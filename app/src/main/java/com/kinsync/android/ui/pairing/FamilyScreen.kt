package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kinsync.android.R
import com.kinsync.android.heartbeat.CheckInStatus
import com.kinsync.android.lastactive.SharingState
import com.kinsync.android.pairing.PairingCode
import com.kinsync.android.pairing.PairingLimits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The elder's family: who is connected, and a code to connect someone new. [menu] leads to the other pages. */
@Composable
fun FamilyScreen(viewModel: FamilyViewModel, isTestTiming: Boolean, menu: @Composable () -> Unit) {
    val state by viewModel.state.collectAsState()
    val checkInStatus by viewModel.checkInStatus.collectAsState()
    val sharing by viewModel.sharing.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepUpToDate() }
    }
    val context = LocalContext.current
    var areNotificationsOn by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        areNotificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    FamilyContent(
        state = state,
        checkInStatus = checkInStatus,
        sharing = sharing,
        onSharingChange = viewModel::onSharingChange,
        onRequestCode = viewModel::requestCode,
        areNotificationsOn = areNotificationsOn,
        isTestTiming = isTestTiming,
        menu = menu,
    )
}

@Composable
fun FamilyContent(
    state: FamilyUiState,
    checkInStatus: CheckInStatus?,
    sharing: SharingState,
    onSharingChange: (Boolean) -> Unit,
    onRequestCode: () -> Unit,
    areNotificationsOn: Boolean = true,
    isTestTiming: Boolean = false,
    zoneId: ZoneId = ZoneId.systemDefault(),
    now: Instant = Instant.now(),
    menu: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.family_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        CaregiversCard(people = state.caregivers, failure = state.listFailure, now = now, zoneId = zoneId)
        Spacer(Modifier.height(16.dp))
        if (state.justConnected != null) {
            Text(
                stringResource(R.string.family_just_connected, state.justConnected),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
        }
        if (checkInStatus != null) {
            CheckInCard(checkInStatus, zoneId, areNotificationsOn, isTestTiming)
            Spacer(Modifier.height(16.dp))
        }
        SharingCard(sharing, onSharingChange)
        Spacer(Modifier.height(16.dp))
        // Without a family the code comes first; later the elder rarely needs another one.
        if (state.caregivers?.isEmpty() == true) {
            ConnectSection(state, onRequestCode, zoneId)
            Spacer(Modifier.height(24.dp))
            menu()
        } else {
            menu()
            Spacer(Modifier.height(24.dp))
            ConnectSection(state, onRequestCode, zoneId)
        }
    }
}

/** The way to connect a caregiver: an offer, the code, or why there is none. */
@Composable
private fun ConnectSection(state: FamilyUiState, onRequestCode: () -> Unit, zoneId: ZoneId) {
    Column(modifier = Modifier.fillMaxWidth()) {
        when {
            state.code != null -> {
                CodeCard(state.code, zoneId)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onRequestCode,
                    enabled = state.canRequestCode,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.family_new_code))
                }
            }
            state.isFull -> Text(
                stringResource(R.string.family_full, PairingLimits.MAX_CAREGIVERS),
                style = MaterialTheme.typography.bodyLarge,
            )
            else -> {
                Text(
                    stringResource(if (state.hasCodeExpired) R.string.family_code_expired else R.string.family_intro),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onRequestCode,
                    enabled = state.canRequestCode,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (state.isRequestingCode) R.string.pairing_please_wait else R.string.family_show_code,
                        ),
                    )
                }
            }
        }
        if (state.codeFailure != null) {
            Spacer(Modifier.height(16.dp))
            FailureText(
                state.codeFailure,
                conflictText = stringResource(R.string.family_full, PairingLimits.MAX_CAREGIVERS),
            )
        }
    }
}

@Composable
private fun CodeCard(code: PairingCode, zoneId: ZoneId) {
    val validUntil = code.expiresAt.atZone(zoneId).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    // TalkBack reads single digits instead of one large number.
    val spokenCode = code.code.toList().joinToString(" ")
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.family_code_intro), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            Text(
                code.code.chunked(PairingLimits.CODE_LENGTH / 2).joinToString(" "),
                fontSize = 48.sp,
                lineHeight = 56.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { contentDescription = spokenCode },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.family_code_valid_until, validUntil),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
