package com.kinsync.android.lastactive

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the family may see when the elder was last active (FR-9.4). */
data class SharingState(
    /** On until the elder switches it off; nothing is sent before the elder agreed to the consent text. */
    val isOn: Boolean = true,
    /** Switched off, but the backend has not confirmed yet that it deleted the time. */
    val isDeletionPending: Boolean = false,
)

interface SharingStore {
    val state: StateFlow<SharingState>

    /** The elder moved the switch. */
    fun setSharing(isOn: Boolean)

    /** The backend has deleted the time. */
    fun confirmDeletion()
}

/** Keeps the choice in app-private preferences. It outlasts a new registration, so "off" stays off. */
class SharedPreferencesSharingStore(context: Context) : SharingStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val current = MutableStateFlow(
        SharingState(
            isOn = prefs.getBoolean(KEY_IS_ON, true),
            isDeletionPending = prefs.getBoolean(KEY_IS_DELETION_PENDING, false),
        ),
    )

    override val state: StateFlow<SharingState> = current.asStateFlow()

    @Synchronized
    override fun setSharing(isOn: Boolean) = save(SharingState(isOn = isOn, isDeletionPending = !isOn))

    @Synchronized
    override fun confirmDeletion() = save(current.value.copy(isDeletionPending = false))

    private fun save(state: SharingState) {
        prefs.edit()
            .putBoolean(KEY_IS_ON, state.isOn)
            .putBoolean(KEY_IS_DELETION_PENDING, state.isDeletionPending)
            .commit()
        current.value = state
    }

    private companion object {
        const val PREFS_NAME = "kinsync_last_active"
        const val KEY_IS_ON = "is_sharing_on"
        const val KEY_IS_DELETION_PENDING = "is_deletion_pending"
    }
}
