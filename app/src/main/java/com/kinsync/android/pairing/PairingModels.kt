package com.kinsync.android.pairing

import java.time.Instant

/** The code an elder reads out to a caregiver (FR-1.2). */
data class PairingCode(val code: String, val expiresAt: Instant) {
    fun isExpiredAt(now: Instant): Boolean = !now.isBefore(expiresAt)
}

/** The person at the other end of a pairing: a caregiver for an elder, an elder for a caregiver. */
data class LinkedPerson(
    val pairingId: String,
    val profileId: String,
    val displayName: String,
    /** Only for an elder: null if they do not share it or have not sent it yet (FR-9.2). */
    val lastActive: LastActive? = null,
    /** When the caregiver of this pairing last tapped "Check now" (FR-9.5). */
    val lastCheckedAt: Instant? = null,
)

/** When an elder last used the phone, and when the phone last said so. */
data class LastActive(val at: Instant, val reportedAt: Instant)

/** Limits set by the backend (api-contract.md §4). */
object PairingLimits {
    const val CODE_LENGTH = 6
    const val MAX_CAREGIVERS = 3
}
