package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.lastactive.SharingState

/** Lets the elder decide whether the family sees when they were last active (FR-9.4). */
@Composable
fun SharingCard(sharing: SharingState, onSharingChange: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            // The whole row is the switch, so it is easy to hit and TalkBack reads text and state together.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = sharing.isOn, role = Role.Switch, onValueChange = onSharingChange),
            ) {
                Text(
                    stringResource(R.string.sharing_switch),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(16.dp))
                Switch(checked = sharing.isOn, onCheckedChange = null)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(
                    when {
                        sharing.isOn -> R.string.sharing_on
                        sharing.isDeletionPending -> R.string.sharing_deletion_pending
                        else -> R.string.sharing_off
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
