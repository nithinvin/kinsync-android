package com.kinsync.android.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.R
import com.kinsync.android.heartbeat.NudgePhase
import com.kinsync.android.ui.vacation.CurrentVacation
import com.kinsync.android.ui.vacation.vacationDateText
import com.kinsync.android.vacation.VacationPeriod
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ElderHomeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private val today = LocalDate.of(2027, 1, 4)
    private val clicks = mutableListOf<String>()
    private var nudgePhase by mutableStateOf(NudgePhase.NONE)

    private fun show(vacation: VacationPeriod? = null) {
        composeRule.setContent {
            ElderHome(
                nudgePhase = nudgePhase,
                onConfirmOk = { clicks += "ok" },
                vacation = CurrentVacation(today, vacation),
                onOpenVacation = { clicks += "vacation" },
            ) {
                Text("family")
                // Longer than any screen, so that the page has to scroll.
                Spacer(Modifier.height(2000.dp))
                ElderMenu(
                    onOpenSummary = { clicks += "summary" },
                    onOpenTimeline = { clicks += "timeline" },
                    onOpenVacation = { clicks += "vacation" },
                    onOpenDetails = { clicks += "details" },
                )
            }
        }
    }

    @Test
    fun usualDay_showsTheAppNameAndTheFamilyOnly() {
        show()

        composeRule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText("family").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nudge_confirm)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.vacation_open_change)).assertDoesNotExist()
    }

    @Test
    fun menu_opensEveryOtherPage() {
        show()

        listOf(
            R.string.summary_title,
            R.string.home_open_timeline,
            R.string.vacation_title,
            R.string.home_open_details,
        ).forEach { composeRule.onNodeWithText(text(it)).performScrollTo().performClick() }

        assertEquals(listOf("summary", "timeline", "vacation", "details"), clicks)
    }

    @Test
    fun question_comesIntoViewWhileThePageIsScrolledDown() {
        show()
        composeRule.onNodeWithText(text(R.string.home_open_details)).performScrollTo()

        nudgePhase = NudgePhase.ASKING

        composeRule.onNodeWithText(text(R.string.nudge_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.nudge_confirm)).performClick()
        assertEquals(listOf("ok"), clicks)
    }

    @Test
    fun missedCheckIn_saysThatTheFamilyMayBeTold() {
        nudgePhase = NudgePhase.MISSED
        show()

        composeRule.onNodeWithText(text(R.string.nudge_missed_body)).assertIsDisplayed()
    }

    @Test
    fun vacation_isShownAtTheTopAndCanBeChanged() {
        show(VacationPeriod(today, today.plusDays(2)))

        composeRule.onNodeWithText(text(R.string.vacation_on, vacationDateText(today.plusDays(2)))).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.vacation_open_change)).performClick()

        assertEquals(listOf("vacation"), clicks)
    }
}
