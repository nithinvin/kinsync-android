package com.kinsync.android.lastactive

import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventDao
import com.kinsync.android.collector.UnlockEventType

/** Works out when a person last used this phone (FR-9.1, rules in ADR-0008). */
class LastPhoneUse(
    private val dao: UnlockEventDao,
    /** True while the screen is on and the phone is unlocked. */
    private val isInUse: () -> Boolean,
) {
    /** The present moment while the phone is in use, otherwise the end of the last use; null if there is none. */
    suspend fun at(nowEpochMillis: Long): Long? {
        if (isInUse()) return nowEpochMillis
        val unlockedAt = dao.latestUnlock(nowEpochMillis) ?: return null
        return endOfUse(unlockedAt, dao.eventsBetween(unlockedAt, nowEpochMillis))
    }

    companion object {
        /** With a fingerprint, Android may report the unlock just before the screen that it turned on. */
        private const val SCREEN_ON_DELAY_MILLIS = 5_000L

        /**
         * The use ends when the screen turns off. If that was missed, for example because the battery ran
         * out, only the unlock is certain: a later time would tell the family that all is well without proof.
         *
         * [events] are those from the unlock on, oldest first.
         */
        fun endOfUse(unlockedAtEpochMillis: Long, events: List<UnlockEvent>): Long {
            val change = events.firstOrNull { event ->
                when (event.eventType) {
                    UnlockEventType.SCREEN_OFF -> true
                    UnlockEventType.SCREEN_ON ->
                        event.timestampEpochMillis > unlockedAtEpochMillis + SCREEN_ON_DELAY_MILLIS
                    UnlockEventType.USER_PRESENT -> false
                }
            }
            val hasTurnedOff = change?.eventType == UnlockEventType.SCREEN_OFF
            return if (change != null && hasTurnedOff) change.timestampEpochMillis else unlockedAtEpochMillis
        }
    }
}
