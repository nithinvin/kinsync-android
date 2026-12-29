package com.kinsync.android.ui.alerts

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.R
import com.kinsync.android.alerts.FamilyAlert
import com.kinsync.android.alerts.FamilyAlerts
import com.kinsync.android.network.ApiFailure
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlertsContentTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val alert = FamilyAlert("a1", "Amma", Instant.parse("2027-01-21T03:15:40Z"))
    private val resolvedIds = mutableListOf<String>()

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private fun show(state: AlertsUiState) {
        composeRule.setContent {
            Column {
                AlertsContent(state = state, onResolve = { resolvedIds += it }, zoneId = ZoneOffset.UTC)
                ResolvedAlerts(state.alerts?.resolved.orEmpty(), ZoneOffset.UTC)
            }
        }
    }

    private fun tap(id: Int) = composeRule.onNodeWithText(text(id)).performClick()

    @Test
    fun openAlertIsResolvedOnlyAfterTheQuestion() {
        show(AlertsUiState(FamilyAlerts(open = listOf(alert))))
        composeRule.onNodeWithText(text(R.string.alert_open_title, "Amma")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.alert_open_body, "Thu 21 Jan, 03:15")).assertIsDisplayed()

        tap(R.string.alert_resolve)
        tap(R.string.alert_resolve_cancel)
        assertEquals(emptyList<String>(), resolvedIds)

        tap(R.string.alert_resolve)
        composeRule.onNodeWithText(text(R.string.alert_resolve_question, "Amma")).assertIsDisplayed()
        tap(R.string.alert_resolve_confirm)
        assertEquals(listOf("a1"), resolvedIds)
        composeRule.onNodeWithText(text(R.string.alert_resolve_question, "Amma")).assertDoesNotExist()
    }

    @Test
    fun renewedActivityIsShown() {
        val resumed = alert.copy(activityResumedAt = Instant.parse("2027-01-21T04:30:00Z"))
        show(AlertsUiState(FamilyAlerts(open = listOf(resumed))))

        composeRule.onNodeWithText(text(R.string.alert_resumed_title, "Amma")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.alert_resumed_body, "Thu 21 Jan, 03:15", "Thu 21 Jan, 04:30"))
            .assertIsDisplayed()
    }

    @Test
    fun noOtherAlertCanBeResolvedMeanwhile() {
        val alerts = FamilyAlerts(open = listOf(alert, alert.copy(id = "a2", elderName = "Appa")))
        show(AlertsUiState(alerts, resolvingId = "a1"))

        composeRule.onNodeWithText(text(R.string.pairing_please_wait)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.alert_resolve)).assertIsNotEnabled()
    }

    @Test
    fun resolvedAlertsNameWhoTookCare() {
        val resolvedAt = Instant.parse("2027-01-21T05:00:00Z")
        val resolved = listOf(
            alert.copy(resolvedAt = resolvedAt, resolvedBy = "Priya"),
            alert.copy(id = "a2", elderName = "Appa", resolvedAt = resolvedAt),
        )
        show(AlertsUiState(FamilyAlerts(resolved = resolved)))

        composeRule.onNodeWithText(text(R.string.alerts_none)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.alert_resolved_by, "Priya", "Thu 21 Jan, 05:00")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.alert_resolved_at, "Thu 21 Jan, 05:00")).assertIsDisplayed()
    }

    @Test
    fun outdatedListNeverSaysThatAllIsWell() {
        show(AlertsUiState(FamilyAlerts(), isOutdated = true, resolveFailure = ApiFailure.Unreachable))

        composeRule.onNodeWithText(text(R.string.alerts_outdated)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.pairing_error_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.alerts_none)).assertDoesNotExist()
    }

    @Test
    fun missingPermissionOffersToAllowIt() {
        var requests = 0
        composeRule.setContent { AlertPermissionContent(onAllow = { requests++ }) }

        tap(R.string.alert_permission_allow)

        assertEquals(1, requests)
    }
}
