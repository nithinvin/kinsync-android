package com.kinsync.android.heartbeat

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What this phone has told the backend, and what it still has to tell. */
data class HeartbeatState(
    /** The registration this state belongs to; null before the first heartbeat. */
    val profileId: String? = null,
    /** Number of the latest attempt; every attempt gets a higher one. */
    val sequence: Long = 0,
    /** Activity that the backend has not confirmed yet. */
    val pendingActivityEpochMillis: Long? = null,
    /** Activity and deadline of the latest heartbeat that the backend confirmed. */
    val sentActivityEpochMillis: Long? = null,
    val sentDeadlineEpochMillis: Long? = null,
    /** The deadline above is the relaxed one of a vacation (FR-4.7). */
    val isSentDeadlineRelaxed: Boolean = false,
    /** In a vacation: activity after the one above that is not reported, to avoid too many heartbeats. */
    val unreportedActivityEpochMillis: Long? = null,
)

interface HeartbeatStore {
    val state: StateFlow<HeartbeatState>

    /** Returns only after the state is stored, so a number is never used twice after a crash. */
    fun save(state: HeartbeatState)
}

/** Keeps the state in app-private preferences on this phone. */
class SharedPreferencesHeartbeatStore(context: Context) : HeartbeatStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())

    override val state: StateFlow<HeartbeatState> = current.asStateFlow()

    override fun save(state: HeartbeatState) {
        prefs.edit()
            .putString(KEY_PROFILE_ID, state.profileId)
            .putLong(KEY_SEQUENCE, state.sequence)
            .putOptionalLong(KEY_PENDING_ACTIVITY, state.pendingActivityEpochMillis)
            .putOptionalLong(KEY_SENT_ACTIVITY, state.sentActivityEpochMillis)
            .putOptionalLong(KEY_SENT_DEADLINE, state.sentDeadlineEpochMillis)
            .putBoolean(KEY_SENT_DEADLINE_RELAXED, state.isSentDeadlineRelaxed)
            .putOptionalLong(KEY_UNREPORTED_ACTIVITY, state.unreportedActivityEpochMillis)
            .commit()
        current.value = state
    }

    private fun read() = HeartbeatState(
        profileId = prefs.getString(KEY_PROFILE_ID, null),
        sequence = prefs.getLong(KEY_SEQUENCE, 0),
        pendingActivityEpochMillis = prefs.getOptionalLong(KEY_PENDING_ACTIVITY),
        sentActivityEpochMillis = prefs.getOptionalLong(KEY_SENT_ACTIVITY),
        sentDeadlineEpochMillis = prefs.getOptionalLong(KEY_SENT_DEADLINE),
        isSentDeadlineRelaxed = prefs.getBoolean(KEY_SENT_DEADLINE_RELAXED, false),
        unreportedActivityEpochMillis = prefs.getOptionalLong(KEY_UNREPORTED_ACTIVITY),
    )

    private fun SharedPreferences.Editor.putOptionalLong(key: String, value: Long?): SharedPreferences.Editor =
        if (value == null) remove(key) else putLong(key, value)

    private fun SharedPreferences.getOptionalLong(key: String): Long? =
        if (contains(key)) getLong(key, 0) else null

    private companion object {
        const val PREFS_NAME = "kinsync_heartbeat"
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_SEQUENCE = "sequence"
        const val KEY_PENDING_ACTIVITY = "pending_activity"
        const val KEY_SENT_ACTIVITY = "sent_activity"
        const val KEY_SENT_DEADLINE = "sent_deadline"
        const val KEY_SENT_DEADLINE_RELAXED = "sent_deadline_relaxed"
        const val KEY_UNREPORTED_ACTIVITY = "unreported_activity"
    }
}
