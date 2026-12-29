package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import com.kinsync.android.vacation.VacationPeriod
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgeTest {

    private val zoneId = ZoneId.of("Asia/Kolkata")
    private var now = at("2027-01-18T07:05")
    private var usualDay: UsualDay? = UsualDay(240, 20, 180, 300, 30, setOf(7))
    private var mayCollect = true
    private var vacations = emptyList<VacationPeriod>()
    private val sessions = FakeSessionStore(DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret"))
    private val reported = HeartbeatState(
        profileId = "p1",
        sequence = 1,
        sentActivityEpochMillis = at("2027-01-18T07:05").toEpochMilli(),
        sentDeadlineEpochMillis = at("2027-01-19T08:45").toEpochMilli(),
    )
    private val store = FakeHeartbeatStore(reported)
    private val alarm = FakeAlarm()
    private val notifier = FakeNotifier()

    private val nudge = Nudge(
        repository = PairingRepository(KinSyncApiClient("https://not-used.invalid"), sessions),
        store = store,
        usualDay = { usualDay },
        vacations = { vacations },
        mayCollect = { mayCollect },
        rules = CheckInRules(),
        alarm = alarm,
        notifier = notifier,
        clock = { Clock.fixed(now, zoneId) },
    )

    private class FakeAlarm : NudgeAlarm {
        var at: Instant? = null

        override fun set(at: Instant) {
            this.at = at
        }

        override fun cancel() {
            at = null
        }
    }

    private class FakeNotifier : NudgeNotifier {
        var phase: NudgePhase? = null

        override fun show(phase: NudgePhase) {
            this.phase = phase
        }
    }

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zoneId).toInstant()

    private fun assertAt(time: String, phase: NudgePhase, next: String?) = runBlocking {
        now = at(time)
        nudge.update()
        assertEquals(phase, notifier.phase)
        assertEquals(phase, nudge.phase.value)
        assertEquals(next?.let(::at), alarm.at)
    }

    @Test
    fun `asks at the end of the window and again after the grace period`() {
        assertAt("2027-01-18T07:05", NudgePhase.NONE, next = "2027-01-19T08:00")
        assertAt("2027-01-19T07:59", NudgePhase.NONE, next = "2027-01-19T08:00")
        assertAt("2027-01-19T08:00", NudgePhase.ASKING, next = "2027-01-19T08:30")
        assertAt("2027-01-19T08:30", NudgePhase.MISSED, next = null)
    }

    @Test
    fun `a phone that was off for days shows the missed check-in at once`() {
        assertAt("2027-01-22T10:00", NudgePhase.MISSED, next = null)
    }

    @Test
    fun `activity takes the question back even before it is delivered`() {
        assertAt("2027-01-19T08:10", NudgePhase.ASKING, next = "2027-01-19T08:30")

        store.save(reported.copy(pendingActivityEpochMillis = at("2027-01-19T08:10").toEpochMilli()))

        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = "2027-01-20T08:00")
    }

    @Test
    fun `nobody is asked before the first report or without a usual day`() {
        store.save(HeartbeatState("p1"))
        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = null)

        store.save(reported)
        usualDay = null
        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = null)
    }

    @Test
    fun `nobody is asked without consent, during withdrawal or for an old registration`() {
        mayCollect = false
        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = null)
        mayCollect = true
        assertAt("2027-01-19T08:10", NudgePhase.ASKING, next = "2027-01-19T08:30")

        sessions.session.value = DeviceSession("p2", ProfileRole.ELDER, "Amma", "other")
        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = null)

        sessions.session.value = DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret")
        runBlocking { sessions.markWithdrawing() }
        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = null)
    }

    @Test
    fun `stopping removes the question and the alarm`() {
        assertAt("2027-01-19T08:10", NudgePhase.ASKING, next = "2027-01-19T08:30")

        nudge.cancel()

        assertEquals(NudgePhase.NONE, notifier.phase)
        assertEquals(NudgePhase.NONE, nudge.phase.value)
        assertNull(alarm.at)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `follows new reports by itself`() = runTest(UnconfinedTestDispatcher()) {
        now = at("2027-01-19T08:10")
        backgroundScope.launch { nudge.keepUpToDate() }
        assertEquals(NudgePhase.ASKING, nudge.phase.value)

        store.save(
            reported.copy(
                sentActivityEpochMillis = now.toEpochMilli(),
                sentDeadlineEpochMillis = at("2027-01-20T08:45").toEpochMilli(),
            ),
        )

        assertEquals(NudgePhase.NONE, nudge.phase.value)
        assertEquals(at("2027-01-20T08:00"), alarm.at)
    }

    @Test
    fun `in a vacation a late morning is fine and the question comes after 24 hours`() {
        vacations = listOf(VacationPeriod(LocalDate.of(2027, 1, 18), LocalDate.of(2027, 1, 22)))
        store.save(
            reported.copy(
                sentActivityEpochMillis = at("2027-01-18T20:00").toEpochMilli(),
                sentDeadlineEpochMillis = at("2027-01-19T23:45").toEpochMilli(),
                isSentDeadlineRelaxed = true,
                unreportedActivityEpochMillis = at("2027-01-18T22:00").toEpochMilli(),
            ),
        )

        assertAt("2027-01-19T12:00", NudgePhase.NONE, next = "2027-01-19T22:00")
        assertAt("2027-01-19T22:00", NudgePhase.ASKING, next = "2027-01-19T22:30")
        assertAt("2027-01-19T22:30", NudgePhase.MISSED, next = null)
    }

    @Test
    fun `an offline vacation change already moves the question`() {
        vacations = listOf(VacationPeriod(LocalDate.of(2027, 1, 19), LocalDate.of(2027, 1, 22)))
        store.save(reported.copy(pendingActivityEpochMillis = at("2027-01-18T20:00").toEpochMilli()))

        assertAt("2027-01-19T08:10", NudgePhase.NONE, next = "2027-01-19T20:00")
    }
}
