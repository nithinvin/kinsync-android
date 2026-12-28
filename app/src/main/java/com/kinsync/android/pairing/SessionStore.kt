package com.kinsync.android.pairing

import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.StateFlow

/** Keeps this phone's registration. */
interface SessionStore {
    /** The current registration; null while the phone is not registered. */
    val session: StateFlow<DeviceSession?>

    /** True while the backend still has to be told that the elder withdrew consent (FR-7.3). */
    val isWithdrawing: StateFlow<Boolean>

    /**
     * Replaces the stored registration.
     *
     * @throws GeneralSecurityException if the phone cannot store it safely
     */
    suspend fun save(session: DeviceSession)

    /** Remembers the withdrawal until [clear], also after a restart. */
    suspend fun markWithdrawing()

    suspend fun clear()
}
