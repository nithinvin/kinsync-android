package com.kinsync.android.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.pairing.ProfileRole

/** First screen on a new phone: who is going to use KinSync here (FR-1.1)? */
@Composable
fun RoleSelectionScreen(onRoleChosen: (ProfileRole) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.role_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.role_intro), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        RoleCard(
            title = stringResource(R.string.role_elder_title),
            body = stringResource(R.string.role_elder_body),
            onClick = { onRoleChosen(ProfileRole.ELDER) },
        )
        Spacer(Modifier.height(16.dp))
        RoleCard(
            title = stringResource(R.string.role_caregiver_title),
            body = stringResource(R.string.role_caregiver_body),
            onClick = { onRoleChosen(ProfileRole.CAREGIVER) },
        )
    }
}

@Composable
private fun RoleCard(title: String, body: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
