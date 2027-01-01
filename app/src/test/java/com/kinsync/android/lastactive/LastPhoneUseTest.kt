package com.kinsync.android.lastactive

import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventType
import com.kinsync.android.collector.UnlockEventType.SCREEN_OFF
import com.kinsync.android.collector.UnlockEventType.SCREEN_ON
import com.kinsync.android.collector.UnlockEventType.USER_PRESENT
import org.junit.Assert.assertEquals
import org.junit.Test

class LastPhoneUseTest {

    private fun endOfUse(vararg events: Pair<UnlockEventType, Long>): Long =
        LastPhoneUse.endOfUse(
            UNLOCK,
            events.map { (type, time) -> UnlockEvent(eventType = type, timestampEpochMillis = time) },
        )

    @Test
    fun `the use ends when the screen turns off`() {
        assertEquals(
            UNLOCK + 90_000,
            endOfUse(USER_PRESENT to UNLOCK, SCREEN_OFF to UNLOCK + 90_000),
        )
    }

    @Test
    fun `a screen that lights up by itself later does not count`() {
        assertEquals(
            UNLOCK + 90_000,
            endOfUse(
                USER_PRESENT to UNLOCK,
                SCREEN_OFF to UNLOCK + 90_000,
                SCREEN_ON to UNLOCK + 7_200_000,
                SCREEN_OFF to UNLOCK + 7_210_000,
            ),
        )
    }

    @Test
    fun `a missed screen-off counts as the unlock only`() {
        assertEquals(UNLOCK, endOfUse(USER_PRESENT to UNLOCK))
        assertEquals(
            UNLOCK,
            endOfUse(
                USER_PRESENT to UNLOCK,
                SCREEN_ON to UNLOCK + 7_200_000,
                SCREEN_OFF to UNLOCK + 7_210_000,
            ),
        )
    }

    @Test
    fun `a fingerprint may unlock the phone just before the screen turns on`() {
        assertEquals(
            UNLOCK + 90_000,
            endOfUse(USER_PRESENT to UNLOCK, SCREEN_ON to UNLOCK + 40, SCREEN_OFF to UNLOCK + 90_000),
        )
    }

    private companion object {
        const val UNLOCK = 1_800_000_000_000
    }
}
