package com.kinsync.android.ui.debug

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.R
import com.kinsync.android.activityrecognition.ActivityTransitionRecord
import com.kinsync.android.activityrecognition.CoarseActivity
import com.kinsync.android.activityrecognition.CurrentActivityStatus
import com.kinsync.android.activityrecognition.TransitionKind
import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.charging.ChargingEvent
import com.kinsync.android.charging.ChargingEventType
import com.kinsync.android.movement.LastMovedStatus
import com.kinsync.android.ui.common.AppUsageRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugEventListContentTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var stopClicks = 0

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun show(
        baseline: Baseline? = null,
        isUsageAccessGranted: Boolean = true,
        appUsage: List<AppUsageRow> = emptyList(),
        lastMoved: LastMovedStatus = LastMovedStatus.NotYet,
        activityStatus: CurrentActivityStatus = CurrentActivityStatus.NotYet,
        recentActivity: List<ActivityTransitionRecord> = emptyList(),
        recentCharging: List<ChargingEvent> = emptyList(),
        onAllowActivityRecognition: () -> Unit = {},
    ) {
        composeRule.setContent {
            DebugEventListContent(
                health = null,
                baseline = baseline,
                isUsageAccessGranted = isUsageAccessGranted,
                appUsage = appUsage,
                lastMoved = lastMoved,
                activityStatus = activityStatus,
                recentActivity = recentActivity,
                recentCharging = recentCharging,
                events = emptyList(),
                onAllowActivityRecognition = onAllowActivityRecognition,
                onRevokeConsent = { stopClicks++ },
            )
        }
    }

    @Test
    fun baselineReady_showsTheUsualDay() {
        val usualDay = UsualDay(
            firstUnlockMinute = 240,
            firstUnlockSpreadMinutes = 20,
            windowStartMinute = 180,
            windowEndMinute = 300,
            unlockCount = 42,
            activeHours = setOf(7, 8),
        )
        show(baseline = Baseline(computedAtEpochMillis = 0L, usableDayCount = 14, usualDay = usualDay))

        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.usual_day_first_unlock, "07:00", "06:00", "08:00"),
        ).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.usual_day_active_hours, "07:00–09:00"))
            .assertIsDisplayed()
    }

    @Test
    fun baselineNotReady_showsHowManyDaysAreThere() {
        show(baseline = Baseline(computedAtEpochMillis = 0L, usableDayCount = 3, usualDay = null))

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.usual_day_learning, 3, 7))
            .assertIsDisplayed()
    }

    @Test
    fun appUsageRows_showNameAndTime() {
        show(
            isUsageAccessGranted = true,
            appUsage = listOf(AppUsageRow("com.example.maps", "Maps", 65 * 60_000L)),
        )

        composeRule.onNodeWithText("Maps").assertIsDisplayed()
        composeRule.onNodeWithText("1 h 05 min").assertIsDisplayed()
    }

    @Test
    fun noUsageYet_showsEmptyMessage() {
        show(isUsageAccessGranted = true, appUsage = emptyList())

        composeRule.onNodeWithText(text(R.string.debug_app_usage_empty)).assertIsDisplayed()
    }

    @Test
    fun usageAccessOff_saysSoInsteadOfRows() {
        show(
            isUsageAccessGranted = false,
            appUsage = listOf(AppUsageRow("com.example.maps", "Maps", 60_000L)),
        )

        composeRule.onNodeWithText(text(R.string.debug_app_usage_no_access)).assertIsDisplayed()
        composeRule.onNodeWithText("Maps").assertDoesNotExist()
    }

    @Test
    fun noMotionSensor_saysLastMovedIsNotAvailable() {
        show(lastMoved = LastMovedStatus.NotAvailable)

        composeRule.onNodeWithText(text(R.string.debug_last_moved_not_available)).assertIsDisplayed()
    }

    @Test
    fun noMovementYet_saysSo() {
        show(lastMoved = LastMovedStatus.NotYet)

        composeRule.onNodeWithText(text(R.string.debug_last_moved_not_yet)).assertIsDisplayed()
    }

    @Test
    fun activityPermissionOff_offersToAllowIt() {
        var allowClicks = 0
        show(activityStatus = CurrentActivityStatus.NoPermission, onAllowActivityRecognition = { allowClicks++ })

        composeRule.onNodeWithText(text(R.string.debug_activity_no_permission)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.debug_activity_allow)).performClick()

        assertEquals(1, allowClicks)
    }

    @Test
    fun noActivityYet_saysSo() {
        show(activityStatus = CurrentActivityStatus.NotYet)

        composeRule.onNodeWithText(text(R.string.debug_activity_not_yet)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.debug_activity_allow)).assertDoesNotExist()
    }

    @Test
    fun recentTransitions_areListedInPlainWords() {
        val walking = composeRule.activity.getString(R.string.activity_walking)
        show(
            activityStatus = CurrentActivityStatus.Doing(CoarseActivity.WALKING, 2_000L),
            recentActivity = listOf(
                ActivityTransitionRecord(id = 2, activity = CoarseActivity.WALKING, kind = TransitionKind.ENTER, timestampEpochMillis = 2_000L),
                ActivityTransitionRecord(id = 1, activity = CoarseActivity.WALKING, kind = TransitionKind.EXIT, timestampEpochMillis = 1_000L),
            ),
        )

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.debug_activity_started, walking))
            .assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.debug_activity_ended, walking))
            .assertIsDisplayed()
    }

    @Test
    fun stopMonitoring_asksFirst() {
        show()

        composeRule.onNodeWithText(text(R.string.debug_revoke_consent)).performClick()
        composeRule.onNodeWithText(text(R.string.stop_dialog_body)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.stop_dialog_cancel)).performClick()
        assertEquals(0, stopClicks)

        composeRule.onNodeWithText(text(R.string.debug_revoke_consent)).performClick()
        composeRule.onNodeWithText(text(R.string.stop_dialog_confirm)).performClick()
        assertEquals(1, stopClicks)
        composeRule.onNodeWithText(text(R.string.stop_dialog_body)).assertDoesNotExist()
    }

    @Test
    fun charging_showsTheLatestEvents() {
        show(recentCharging = listOf(ChargingEvent(1, ChargingEventType.STOPPED, 1_791_536_340_000L)))

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.charging_stopped)))
        composeRule.onNodeWithText(text(R.string.charging_stopped)).assertIsDisplayed()
    }

    @Test
    fun noChargingYet_isExplained() {
        show()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.debug_charging_not_yet)))
        composeRule.onNodeWithText(text(R.string.debug_charging_not_yet)).assertIsDisplayed()
    }
}
