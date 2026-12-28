package com.kinsync.android.pairing

import java.time.Instant

/** The code an elder reads out to a caregiver (FR-1.2). */
data class PairingCode(val code: String, val expiresAt: Instant) {
    fun isExpiredAt(now: Instant): Boolean = !now.isBefore(expiresAt)
}

/** The person at the other end of a pairing: a caregiver for an elder, an elder for a caregiver. */
data class LinkedPerson(val pairingId: String, val displayName: String)

/** Limits set by the backend (api-contract.md §4). */
object PairingLimits {
    const val CODE_LENGTH = 6
    const val MAX_CAREGIVERS = 3
}
