package com.kinsync.android.ui

import com.kinsync.android.consent.ConsentState
import com.kinsync.android.pairing.ProfileRole

/**
 * Route constants. An elder goes through the onboarding flow to the summary (main) screen and from
 * there to the "My day" timeline, the family screen, vacation mode and the debug screen. A caregiver enters a name
 * and then only sees the caregiver screen.
 */
object KinSyncDestinations {
    const val ROLE = "role"
    const val CONSENT = "consent"
    const val USAGE_ACCESS = "usage_access"
    const val ACTIVITY_RECOGNITION = "activity_recognition"
    const val BATTERY_OPTIMIZATION = "battery_optimization"

    /** The elder's main page. */
    const val FAMILY = "family"
    const val SUMMARY = "summary"
    const val TIMELINE = "timeline"
    const val VACATION = "vacation"
    const val DEBUG = "debug"
    const val CAREGIVER_REGISTRATION = "caregiver_registration"
    const val CAREGIVER = "caregiver"

    /**
     * First screen for the given consent state and registration. The role is not stored on its own:
     * finished onboarding means an elder's phone, and a registration names its role. An elder who
     * must agree to a new consent text sees the consent screen; a phone without either is new.
     */
    fun startDestinationFor(state: ConsentState, registeredRole: ProfileRole?): String = when {
        state.canCollect -> FAMILY
        state.onboardingComplete -> CONSENT
        registeredRole == ProfileRole.CAREGIVER -> CAREGIVER
        registeredRole == ProfileRole.ELDER -> CONSENT
        else -> ROLE
    }

    /**
     * Screen to open after the elder agrees on the consent screen. Someone re-consenting after an
     * upgrade has already granted the onboarding permissions, so they go straight back to the
     * main screen.
     */
    fun afterConsentFor(state: ConsentState): String =
        if (state.onboardingComplete) FAMILY else USAGE_ACCESS

    /**
     * Screen to open after the activity-recognition screen. During onboarding the next step is
     * the battery screen; once onboarding is done, the screen was opened from the summary or
     * debug screen, so it goes back.
     */
    fun afterActivityRecognitionFor(state: ConsentState): String =
        if (state.onboardingComplete) FAMILY else BATTERY_OPTIMIZATION
}
