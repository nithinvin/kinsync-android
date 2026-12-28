package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.UsualDay
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckInStatusTest {

    private companion object {
        const val NUDGE_AT = 10_000L
        const val DEADLINE = NUDGE_AT + 45 * 60_000L
    }

    private val ready = Baseline(0, 14, UsualDay(240, 20, 180, 300, 30, setOf(7)))
    private val delivered = HeartbeatState("p1", 3, null, sentActivityEpochMillis = 100, sentDeadlineEpochMillis = DEADLINE)

    private fun status(baseline: Baseline?, state: HeartbeatState, profileId: String? = "p1", now: Long = 150) =
        CheckInStatus.of(baseline, state, profileId, now)

    @Test
    fun `too few days means learning`() {
        assertEquals(CheckInStatus.Learning(0), status(null, HeartbeatState()))
        assertEquals(CheckInStatus.Learning(5), status(Baseline(0, 5, null), HeartbeatState()))
    }

    @Test
    fun `ready but nothing sent yet waits for activity`() {
        assertEquals(CheckInStatus.WaitingForActivity, status(ready, HeartbeatState()))
    }

    @Test
    fun `a confirmed heartbeat is shown until the elder is asked`() {
        assertEquals(CheckInStatus.Delivered(100, DEADLINE), status(ready, delivered))
        assertEquals(CheckInStatus.Delivered(100, DEADLINE), status(ready, delivered, now = NUDGE_AT - 1))
        assertEquals(CheckInStatus.Overdue(100), status(ready, delivered, now = NUDGE_AT))
        assertEquals(CheckInStatus.Overdue(100), status(ready, delivered, now = DEADLINE + 1))
    }

    @Test
    fun `an unconfirmed activity comes first`() {
        assertEquals(CheckInStatus.NotDelivered, status(ready, delivered.copy(pendingActivityEpochMillis = 160)))
    }

    @Test
    fun `a heartbeat of an earlier registration does not count`() {
        assertEquals(CheckInStatus.WaitingForActivity, status(ready, delivered, profileId = "p2"))
    }
}
