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

    @Test
    fun `in a vacation the elder is overdue 24 hours after the latest activity`() {
        val day = 24 * 60 * 60_000L
        val relaxed = delivered.copy(
            sentDeadlineEpochMillis = 100 + day + (3 * 60 + 45) * 60_000L,
            isSentDeadlineRelaxed = true,
            unreportedActivityEpochMillis = 5_000,
        )

        assertEquals(CheckInStatus.Delivered::class, status(ready, relaxed, now = 5_000 + day - 1)::class)
        assertEquals(CheckInStatus.Overdue(100), status(ready, relaxed, now = 5_000 + day))
    }
}
