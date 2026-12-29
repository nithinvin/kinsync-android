package com.kinsync.android.ui.vacation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.R
import com.kinsync.android.vacation.VacationDraft
import com.kinsync.android.vacation.VacationPeriod
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VacationContentTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2027, 1, 18)
    private val moves = mutableListOf<String>()
    private var saves = 0
    private var ends = 0

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private fun show(
        period: VacationPeriod? = null,
        delivery: DeadlineDelivery = DeadlineDelivery.UP_TO_DATE,
        isSaving: Boolean = false,
    ) {
        val state = VacationUiState(
            current = CurrentVacation(today, period),
            draft = VacationDraft.of(period, today),
            delivery = delivery,
            isSaving = isSaving,
        )
        composeRule.setContent {
            VacationContent(
                state = state,
                onMoveFirstDay = { moves += "first $it" },
                onMoveLastDay = { moves += "last $it" },
                onSave = { saves++ },
                onEnd = { ends++ },
            )
        }
    }

    private fun assertShown(text: String) {
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun moveButton(date: Int, direction: Int) = composeRule.onNodeWithContentDescription(
        text(R.string.vacation_move_description, text(date), text(direction)),
    ).performScrollTo()

    @Test
    fun off_suggestsDatesAndCanBeTurnedOn() {
        show()

        assertShown(text(R.string.vacation_off))
        assertShown(vacationDateText(today))
        assertShown(vacationDateText(today.plusDays(2)))
        assertShown(composeRule.activity.resources.getQuantityString(R.plurals.vacation_length, 3, 3, 14))
        moveButton(R.string.vacation_first_day, R.string.vacation_day_earlier).assertIsNotEnabled()
        moveButton(R.string.vacation_first_day, R.string.vacation_day_later).performClick()
        moveButton(R.string.vacation_last_day, R.string.vacation_day_earlier).performClick()
        composeRule.onNodeWithText(text(R.string.vacation_turn_on)).performScrollTo().performClick()

        assertEquals(listOf("first 1", "last -1"), moves)
        assertEquals(1, saves)
    }

    @Test
    fun on_showsTheEndAndCanBeEnded() {
        show(VacationPeriod(today.minusDays(1), today.plusDays(4)))

        composeRule.onNodeWithText(text(R.string.vacation_on, vacationDateText(today.plusDays(4)))).assertIsDisplayed()
        moveButton(R.string.vacation_first_day, R.string.vacation_day_later).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.vacation_save_dates)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.vacation_end)).performScrollTo().performClick()

        assertEquals(1, ends)
    }

    @Test
    fun planned_canBeCancelled() {
        show(VacationPeriod(today.plusDays(1), today.plusDays(4)))

        assertShown(
            text(R.string.vacation_planned, vacationDateText(today.plusDays(1)), vacationDateText(today.plusDays(4))),
        )
        composeRule.onNodeWithText(text(R.string.vacation_cancel)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun lastDay_saysWhatHappensTomorrow() {
        show(VacationPeriod(today.minusDays(1), today))

        assertShown(text(R.string.vacation_last_day_today))
        composeRule.onNodeWithText(text(R.string.vacation_end)).assertDoesNotExist()
    }

    @Test
    fun offline_saysThatTheChangeHasNotReachedTheServer() {
        show(VacationPeriod(today, today.plusDays(4)), DeadlineDelivery.WAITING)

        assertShown(text(R.string.vacation_not_delivered))
    }

    @Test
    fun withoutFamily_saysThatNobodyIsTold() {
        show(delivery = DeadlineDelivery.NOT_PROTECTED)

        assertShown(text(R.string.vacation_not_protected))
    }

    @Test
    fun saving_blocksTheButtonsAndShowsNoWarningYet() {
        show(delivery = DeadlineDelivery.WAITING, isSaving = true)

        composeRule.onNodeWithText(text(R.string.pairing_please_wait)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.vacation_not_delivered)).assertDoesNotExist()
        moveButton(R.string.vacation_last_day, R.string.vacation_day_later).assertIsNotEnabled()
    }
}
