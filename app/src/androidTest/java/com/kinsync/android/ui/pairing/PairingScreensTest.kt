package com.kinsync.android.ui.pairing

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.R
import com.kinsync.android.heartbeat.CheckInStatus
import com.kinsync.android.lastactive.SharingState
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.pairing.LastActive
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingCode
import com.kinsync.android.pairing.PairingLimits
import com.kinsync.android.pairing.ProfileRole
import com.kinsync.android.ui.common.AppPage
import com.kinsync.android.ui.onboarding.RoleSelectionScreen
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PairingScreensTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.parse("2027-01-21T09:10:00Z")
    private val checked = mutableListOf<String>()
    private var sharing by mutableStateOf(SharingState())

    private fun elder(lastActive: LastActive?) = LinkedPerson("x", "e1", "Amma", lastActive)

    private val recent = LastActive(
        at = Instant.parse("2027-01-20T21:30:00Z"),
        reportedAt = Instant.parse("2027-01-21T09:02:00Z"),
    )

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private fun assertShown(text: String) {
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun showFamily(
        state: FamilyUiState,
        checkInStatus: CheckInStatus? = null,
        areNotificationsOn: Boolean = true,
        isTestTiming: Boolean = false,
    ) {
        composeRule.setContent {
            AppPage {
                FamilyContent(
                    state = state,
                    checkInStatus = checkInStatus,
                    sharing = sharing,
                    onSharingChange = { sharing = SharingState(isOn = it, isDeletionPending = !it) },
                    onRequestCode = {},
                    areNotificationsOn = areNotificationsOn,
                    isTestTiming = isTestTiming,
                    zoneId = ZoneOffset.UTC,
                    now = now,
                )
            }
        }
    }

    private fun showCaregiver(state: CaregiverUiState) {
        composeRule.setContent {
            CaregiverContent(
                state = state,
                onCodeChange = {},
                onRedeem = {},
                onRetry = {},
                onCheck = { checked += it.displayName },
                now = now,
                zoneId = ZoneOffset.UTC,
            )
        }
    }

    @Test
    fun roleSelection_reportsTheChosenRole() {
        val chosen = mutableListOf<ProfileRole>()
        composeRule.setContent { RoleSelectionScreen(onRoleChosen = { chosen += it }) }

        composeRule.onNodeWithText(text(R.string.role_elder_title)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.role_caregiver_title)).performScrollTo().performClick()

        assertEquals(listOf(ProfileRole.ELDER, ProfileRole.CAREGIVER), chosen)
    }

    @Test
    fun registration_continuesOnlyWithAName() {
        composeRule.setContent {
            AppPage { RegistrationContent(ProfileRole.CAREGIVER, RegistrationUiState(name = " "), {}, {}) }
        }

        assertShown(text(R.string.registration_caregiver_body))
        composeRule.onNodeWithText(text(R.string.registration_continue)).assertIsNotEnabled()
    }

    @Test
    fun registration_showsWhyItFailed() {
        composeRule.setContent {
            AppPage {
                RegistrationContent(
                    ProfileRole.ELDER,
                    RegistrationUiState(name = "Amma", failure = ApiFailure.Unreachable),
                    {},
                    {},
                )
            }
        }

        assertShown(text(R.string.pairing_error_unreachable))
        composeRule.onNodeWithText(text(R.string.registration_continue)).assertIsEnabled()
    }

    @Test
    fun family_codeIsReadDigitByDigit() {
        showFamily(
            FamilyUiState(
                caregivers = emptyList(),
                code = PairingCode("042917", Instant.parse("2027-01-20T03:25:00Z")),
            ),
        )

        assertShown("042 917")
        composeRule.onNodeWithContentDescription("0 4 2 9 1 7").assertIsDisplayed()
    }

    @Test
    fun family_fullListOffersNoCode() {
        val people = listOf("Priya", "Arun", "Meena").map { LinkedPerson(it, it, it) }
        showFamily(FamilyUiState(caregivers = people))

        assertShown("Meena")
        assertShown(text(R.string.family_full, PairingLimits.MAX_CAREGIVERS))
        composeRule.onNodeWithText(text(R.string.family_show_code)).assertDoesNotExist()
    }

    @Test
    fun family_namesAreUnderHereForYou() {
        showFamily(FamilyUiState(caregivers = listOf(LinkedPerson("x", "p-x", "Priya"))))

        assertShown(text(R.string.family_connected_title))
        assertShown("Priya")
        composeRule.onNodeWithText(text(R.string.family_connect_title)).assertDoesNotExist()
    }

    @Test
    fun family_withoutCaregiverInvitesToConnectSomeone() {
        showFamily(FamilyUiState(caregivers = emptyList()))

        assertShown(text(R.string.family_connect_title))
        composeRule.onNodeWithText(text(R.string.family_connected_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.family_show_code)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun family_offlineBeforeFirstLoadExplainsWhy() {
        showFamily(FamilyUiState(listFailure = ApiFailure.Unreachable))

        assertShown(text(R.string.pairing_error_unreachable))
        composeRule.onNodeWithText(text(R.string.family_show_code)).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun caregiver_wrongCodeIsExplained() {
        showCaregiver(CaregiverUiState(elders = emptyList(), code = "111111", redeemFailure = ApiFailure.NotFound))

        assertShown(text(R.string.caregiver_code_wrong))
        composeRule.onNodeWithText(text(R.string.caregiver_connect)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun caregiver_tooManyTriesSaysHowLongToWait() {
        showCaregiver(
            CaregiverUiState(elders = emptyList(), redeemFailure = ApiFailure.TooManyRequests(540)),
        )

        assertShown(composeRule.activity.resources.getQuantityString(R.plurals.pairing_error_too_many, 9, 9))
    }

    @Test
    fun caregiver_connectedElderIsShown() {
        showCaregiver(CaregiverUiState(elders = listOf(LinkedPerson("x", "p-x", "Amma")), justConnected = "Amma"))

        assertShown("Amma")
        assertShown(text(R.string.caregiver_just_connected, "Amma"))
    }

    @Test
    fun caregiver_everyElderIsListedOnce() {
        showCaregiver(CaregiverUiState(elders = listOf(LinkedPerson("x", "p-x", "Amma"), LinkedPerson("y", "p-y", "Appa"))))

        assertShown(text(R.string.app_name))
        assertShown(text(R.string.caregiver_title))
        assertShown("Amma")
        assertShown("Appa")
        composeRule.onNodeWithText(text(R.string.caregiver_connected_none)).assertDoesNotExist()
    }

    @Test
    fun caregiver_seesTheLastActiveTimeAndCanCheck() {
        showCaregiver(CaregiverUiState(elders = listOf(elder(recent))))

        val lastActive = text(R.string.last_active_at, text(R.string.time_yesterday, "21:30"))
        assertShown(lastActive)
        assertShown(text(R.string.last_active_reported, text(R.string.time_today, "09:02")))
        composeRule.onNodeWithText(text(R.string.last_active_old_report)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.check_now)).performScrollTo().performClick()
        assertEquals(listOf("Amma"), checked)
    }

    @Test
    fun caregiver_isToldWhenThePhoneHasNotReportedForLong() {
        val monday = Instant.parse("2027-01-18T08:12:00Z")
        val old = LastActive(at = monday, reportedAt = monday)
        showCaregiver(CaregiverUiState(elders = listOf(elder(old))))

        assertShown(text(R.string.last_active_at, text(R.string.time_on_day, "Mon 18 Jan", "08:12")))
        assertShown(text(R.string.last_active_old_report))
    }

    @Test
    fun caregiver_cannotAskWhenNothingIsShared() {
        showCaregiver(CaregiverUiState(elders = listOf(elder(null))))

        assertShown(text(R.string.last_active_none))
        composeRule.onNodeWithText(text(R.string.check_now)).assertDoesNotExist()
    }

    @Test
    fun caregiver_waitsForTheAnswer() {
        showCaregiver(CaregiverUiState(elders = listOf(elder(recent)), checks = mapOf("x" to CheckState.Asking)))

        composeRule.onNodeWithText(text(R.string.check_asking)).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun caregiver_noAnswerKeepsTheLastKnownTime() {
        val checks = mapOf("x" to CheckState.NoAnswer(now))
        showCaregiver(CaregiverUiState(elders = listOf(elder(recent)), checks = checks))

        assertShown(text(R.string.check_no_answer))
        assertShown(text(R.string.last_active_at, text(R.string.time_yesterday, "21:30")))
        composeRule.onNodeWithText(text(R.string.check_now)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun family_seesWhoChecked() {
        val priya = LinkedPerson("x", "c1", "Priya", lastCheckedAt = Instant.parse("2027-01-21T08:40:00Z"))
        showFamily(FamilyUiState(caregivers = listOf(priya)))

        assertShown(text(R.string.family_checked, "Priya", text(R.string.time_today, "08:40")))
    }

    @Test
    fun family_sharingCanBeSwitchedOff() {
        showFamily(FamilyUiState(caregivers = emptyList()))
        assertShown(text(R.string.sharing_on))

        composeRule.onNodeWithText(text(R.string.sharing_switch)).assertIsOn().performClick()

        composeRule.onNodeWithText(text(R.string.sharing_switch)).assertIsOff()
        assertShown(text(R.string.sharing_deletion_pending))

        sharing = SharingState(isOn = false)
        assertShown(text(R.string.sharing_off))
    }

    @Test
    fun caregiver_withoutElderSaysSo() {
        showCaregiver(CaregiverUiState(elders = emptyList()))

        assertShown(text(R.string.caregiver_connected_none))
    }

    @Test
    fun family_showsWhatWasSent() {
        val activity = Instant.parse("2027-01-18T07:05:00Z").toEpochMilli()
        val deadline = Instant.parse("2027-01-19T08:45:00Z").toEpochMilli()
        showFamily(FamilyUiState(caregivers = emptyList()), CheckInStatus.Delivered(activity, deadline))

        assertShown(text(R.string.check_in_delivered, "Monday, 07:05", "Tuesday, 08:45"))
    }

    @Test
    fun family_saysThatNothingIsSentWhileLearning() {
        showFamily(FamilyUiState(caregivers = emptyList()), CheckInStatus.Learning(5))

        assertShown(text(R.string.check_in_learning, 5, 7))
    }

    @Test
    fun family_warnsWhenTheElderCannotBeAsked() {
        val activity = Instant.parse("2027-01-18T07:05:00Z").toEpochMilli()
        showFamily(
            FamilyUiState(caregivers = emptyList()),
            CheckInStatus.Overdue(activity),
            areNotificationsOn = false,
            isTestTiming = true,
        )

        assertShown(text(R.string.check_in_overdue, "Monday, 07:05"))
        assertShown(text(R.string.check_in_notifications_off))
        assertShown(text(R.string.check_in_test_timing))
    }

    @Test
    fun disconnecting_offersToTryAgain() {
        var retries = 0
        composeRule.setContent { DisconnectingScreen(onRetry = { retries++ }) }

        composeRule.onNodeWithText(text(R.string.pairing_try_again)).performClick()

        assertEquals(1, retries)
    }
}
