package com.kinsync.android.alerts

import java.time.Instant

/** A missed check-in of an elder, as the backend describes it to a caregiver (FR-4.6). */
data class FamilyAlert(
    val id: String,
    val elderName: String,
    val createdAt: Instant,
    /** When the elder was active again; the alert still stays open until someone resolves it. */
    val activityResumedAt: Instant? = null,
    val resolvedAt: Instant? = null,
    /** Name of the caregiver who resolved it; null while open or if that caregiver has left. */
    val resolvedBy: String? = null,
)

/** The alerts of all elders this caregiver is linked to, newest first. */
data class FamilyAlerts(
    val open: List<FamilyAlert> = emptyList(),
    val resolved: List<FamilyAlert> = emptyList(),
)
