package com.kinsync.android.pairing

import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.MutableStateFlow

/** Keeps the session in memory; [canSave] = false imitates a phone with a broken Keystore. */
class FakeSessionStore(
    initial: DeviceSession? = null,
    private val canSave: Boolean = true,
) : SessionStore {
    override val session = MutableStateFlow(initial)
    override val isWithdrawing = MutableStateFlow(false)

    override suspend fun save(session: DeviceSession) {
        if (!canSave) throw GeneralSecurityException("broken")
        this.session.value = session
        isWithdrawing.value = false
    }

    override suspend fun markWithdrawing() {
        isWithdrawing.value = true
    }

    override suspend fun clear() {
        session.value = null
        isWithdrawing.value = false
    }
}
