package com.kinsync.android.ui.pairing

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
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.ui.common.TitledCard
import com.kinsync.android.ui.common.dayAndTimeText
import java.time.Instant
import java.time.ZoneId

/**
 * The elder's caregivers in one card, with when each last checked (FR-9.5). [people] is null while the list
 * has never been loaded.
 */
@Composable
fun CaregiversCard(people: List<LinkedPerson>?, failure: ApiFailure?, now: Instant, zoneId: ZoneId) {
    val isNobodyConnected = people != null && people.isEmpty()
    TitledCard(
        stringResource(if (isNobodyConnected) R.string.family_connect_title else R.string.family_connected_title),
    ) {
        when {
            isNobodyConnected ->
                Text(stringResource(R.string.family_connect_body), style = MaterialTheme.typography.bodyLarge)
            people == null && failure == null ->
                Text(stringResource(R.string.pairing_loading), style = MaterialTheme.typography.bodyLarge)
            else -> people.orEmpty().forEach { person ->
                Text(
                    person.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                if (person.lastCheckedAt != null) {
                    Text(
                        stringResource(
                            R.string.family_checked,
                            person.displayName,
                            dayAndTimeText(person.lastCheckedAt, now, zoneId),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (failure != null) {
            FailureText(failure)
        }
    }
}

/** One card for each elder of a caregiver. [people] is null while the list has never been loaded. */
@Composable
fun EldersCards(
    people: List<LinkedPerson>?,
    failure: ApiFailure?,
    checks: Map<String, CheckState>,
    onCheck: (LinkedPerson) -> Unit,
    now: Instant,
    zoneId: ZoneId,
) {
    people.orEmpty().forEachIndexed { index, person ->
        if (index > 0) Spacer(Modifier.height(12.dp))
        ElderCard(person, checks[person.pairingId], onCheck = { onCheck(person) }, now = now, zoneId = zoneId)
    }
    if (people.orEmpty().any { it.lastActive != null }) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.last_active_meaning), style = MaterialTheme.typography.bodyMedium)
    }
    when {
        people == null && failure == null -> InfoCard(stringResource(R.string.pairing_loading))
        people != null && people.isEmpty() -> InfoCard(stringResource(R.string.caregiver_connected_none))
    }
    if (failure != null) {
        FailureText(failure)
    }
}

@Composable
private fun InfoCard(text: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
    }
}
