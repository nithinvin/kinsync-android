package com.kinsync.android.ui

import com.kinsync.android.consent.CURRENT_CONSENT_VERSION
import com.kinsync.android.consent.ConsentState
import com.kinsync.android.consent.LEGACY_CONSENT_VERSION
import com.kinsync.android.pairing.ProfileRole
import org.junit.Assert.assertEquals
import org.junit.Test

class KinSyncDestinationsTest {

    private val freshInstall = ConsentState(hasConsented = false, onboardingComplete = false)

    private val phaseOneInstall = ConsentState(
        hasConsented = true,
        onboardingComplete = true,
        consentedVersion = LEGACY_CONSENT_VERSION,
    )

    private val fullyOnboarded = ConsentState(
        hasConsented = true,
        onboardingComplete = true,
        consentedVersion = CURRENT_CONSENT_VERSION,
    )

    @Test
    fun startDestination_freshInstall_isRoleSelection() {
        assertEquals(KinSyncDestinations.ROLE, KinSyncDestinations.startDestinationFor(freshInstall, null))
    }

    @Test
    fun startDestination_phaseOneInstall_isConsent() {
        assertEquals(KinSyncDestinations.CONSENT, KinSyncDestinations.startDestinationFor(phaseOneInstall, null))
    }

    @Test
    fun startDestination_fullyOnboarded_isSummary() {
        assertEquals(KinSyncDestinations.SUMMARY, KinSyncDestinations.startDestinationFor(fullyOnboarded, null))
    }

    @Test
    fun startDestination_consentedButOnboardingUnfinished_isRoleSelection() {
        val state = ConsentState(
            hasConsented = true,
            onboardingComplete = false,
            consentedVersion = CURRENT_CONSENT_VERSION,
        )

        assertEquals(KinSyncDestinations.ROLE, KinSyncDestinations.startDestinationFor(state, null))
    }

    @Test
    fun startDestination_phaseTwoInstall_isConsentAndNeverRoleSelection() {
        val phaseTwoInstall = fullyOnboarded.copy(consentedVersion = 2)

        assertEquals(KinSyncDestinations.CONSENT, KinSyncDestinations.startDestinationFor(phaseTwoInstall, null))
    }

    @Test
    fun startDestination_registeredCaregiver_isCaregiverScreen() {
        assertEquals(
            KinSyncDestinations.CAREGIVER,
            KinSyncDestinations.startDestinationFor(freshInstall, ProfileRole.CAREGIVER),
        )
    }

    @Test
    fun startDestination_registeredElderWhoStoppedMonitoring_isConsent() {
        assertEquals(
            KinSyncDestinations.CONSENT,
            KinSyncDestinations.startDestinationFor(freshInstall, ProfileRole.ELDER),
        )
    }

    @Test
    fun startDestination_registeredAndOnboardedElder_isSummary() {
        assertEquals(
            KinSyncDestinations.SUMMARY,
            KinSyncDestinations.startDestinationFor(fullyOnboarded, ProfileRole.ELDER),
        )
    }

    @Test
    fun afterConsent_freshInstall_continuesOnboarding() {
        assertEquals(KinSyncDestinations.USAGE_ACCESS, KinSyncDestinations.afterConsentFor(freshInstall))
    }

    @Test
    fun afterConsent_reconsent_returnsToMainScreen() {
        assertEquals(KinSyncDestinations.SUMMARY, KinSyncDestinations.afterConsentFor(phaseOneInstall))
    }

    @Test
    fun afterActivityRecognition_duringOnboarding_goesToBatteryScreen() {
        val consentedOnly = ConsentState(
            hasConsented = true,
            onboardingComplete = false,
            consentedVersion = CURRENT_CONSENT_VERSION,
        )

        assertEquals(
            KinSyncDestinations.BATTERY_OPTIMIZATION,
            KinSyncDestinations.afterActivityRecognitionFor(consentedOnly),
        )
    }

    @Test
    fun afterActivityRecognition_fromMainScreen_returnsToMainScreen() {
        assertEquals(KinSyncDestinations.SUMMARY, KinSyncDestinations.afterActivityRecognitionFor(fullyOnboarded))
    }
}
