package com.kinsync.android.ui.pairing

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.kinsync.android.R
import com.kinsync.android.network.ApiFailure

/**
 * Says in plain words why a call failed. [notFoundText] and [conflictText] depend on what was
 * tried, so the screen supplies them where they can happen.
 */
@Composable
fun FailureText(
    failure: ApiFailure,
    notFoundText: String = stringResource(R.string.pairing_error_unexpected),
    conflictText: String = stringResource(R.string.pairing_error_unexpected),
) {
    val text = when (failure) {
        ApiFailure.Unreachable -> stringResource(R.string.pairing_error_unreachable)
        ApiFailure.Unauthorized -> stringResource(R.string.pairing_error_unauthorized)
        ApiFailure.NotFound -> notFoundText
        ApiFailure.Conflict -> conflictText
        is ApiFailure.TooManyRequests -> tooManyRequestsText(failure.retryAfterSeconds)
        ApiFailure.Unexpected -> stringResource(R.string.pairing_error_unexpected)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
        // Read out by TalkBack as soon as it appears.
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun tooManyRequestsText(retryAfterSeconds: Long?): String {
    if (retryAfterSeconds == null) return stringResource(R.string.pairing_error_too_many_later)
    val minutes = minutesRoundedUp(retryAfterSeconds)
    return pluralStringResource(R.plurals.pairing_error_too_many, minutes, minutes)
}

/** Whole minutes to wait, at least one, so that trying again after them always works. */
internal fun minutesRoundedUp(seconds: Long): Int =
    ((seconds + 59) / 60).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
