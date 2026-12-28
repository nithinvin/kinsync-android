package com.kinsync.android.ui.pairing

import androidx.compose.foundation.layout.Column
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

/** The linked people by name. [people] is null while the list has never been loaded. */
@Composable
fun PeopleCard(title: String, emptyText: String, people: List<LinkedPerson>?, failure: ApiFailure?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            when {
                people == null && failure == null ->
                    Text(stringResource(R.string.pairing_loading), style = MaterialTheme.typography.bodyLarge)
                people != null && people.isEmpty() -> Text(emptyText, style = MaterialTheme.typography.bodyLarge)
                else -> people.orEmpty().forEach { person ->
                    Text(
                        person.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            if (failure != null) {
                FailureText(failure)
            }
        }
    }
}
