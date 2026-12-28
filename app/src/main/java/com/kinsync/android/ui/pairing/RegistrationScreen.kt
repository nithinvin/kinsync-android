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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kinsync.android.R
import com.kinsync.android.pairing.ProfileRole

@Composable
fun RegistrationScreen(role: ProfileRole, viewModel: RegistrationViewModel) {
    val state by viewModel.state.collectAsState()
    RegistrationContent(
        role = role,
        state = state,
        onNameChange = viewModel::onNameChange,
        onRegister = viewModel::register,
    )
}

/** Asks for the name the other person will see, and says what is sent to the backend (FR-7.2). */
@Composable
fun RegistrationContent(
    role: ProfileRole,
    state: RegistrationUiState,
    onNameChange: (String) -> Unit,
    onRegister: () -> Unit,
) {
    val title = when (role) {
        ProfileRole.ELDER -> R.string.registration_elder_title
        ProfileRole.CAREGIVER -> R.string.registration_caregiver_title
    }
    val body = when (role) {
        ProfileRole.ELDER -> R.string.registration_elder_body
        ProfileRole.CAREGIVER -> R.string.registration_caregiver_body
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.registration_name_label)) },
            textStyle = MaterialTheme.typography.bodyLarge,
            singleLine = true,
            enabled = !state.isSending,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onRegister() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRegister, enabled = state.canSend, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(
                    if (state.isSending) R.string.pairing_please_wait else R.string.registration_continue,
                ),
            )
        }
        if (state.failure != null) {
            Spacer(Modifier.height(16.dp))
            FailureText(state.failure)
        }
    }
}
