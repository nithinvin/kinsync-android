package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class HeartbeatSenderTest {

    private val zoneId = ZoneId.of("Asia/Kolkata")
    private val untilEight = UsualDay(240, 20, 180, 300, 30, setOf(7))

    private lateinit var server: MockWebServer
    private var now = at("2027-01-18T07:05")
    private var usualDay: UsualDay? = untilEight
    private var mayCollect = true
    private val sessions = FakeSessionStore(DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret"))
    private val store = FakeHeartbeatStore()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zoneId).toInstant()

    private fun sender() = HeartbeatSender(
        repository = PairingRepository(KinSyncApiClient(server.url("/").toString().removeSuffix("/")), sessions),
        store = store,
        usualDay = { usualDay },
        mayCollect = { mayCollect },
        clock = { Clock.fixed(now, zoneId) },
    )

    private fun answer(vararg statuses: Int) = statuses.forEach {
        server.enqueue(MockResponse().setResponseCode(it))
    }

    private suspend fun HeartbeatSender.unlockAt(text: String): HeartbeatOutcome {
        now = at(text)
        return onActivity(now.toEpochMilli())
    }

    private fun nextBody(): JSONObject {
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "No request was sent" }
        assertEquals("POST /heartbeat HTTP/1.1", request.requestLine)
        return JSONObject(request.body.readUtf8())
    }

    private fun assertBody(sequence: Long, deadline: String) {
        val body = nextBody()
        assertEquals(setOf("sequence", "next_deadline_at"), body.keySet())
        assertEquals(sequence, body.getLong("sequence"))
        assertEquals(at(deadline), Instant.parse(body.getString("next_deadline_at")))
    }

    @Test
    fun `first unlock of the day is reported, later ones are not`() = runBlocking {
        answer(204, 204)
        val sender = sender()

        assertEquals(HeartbeatOutcome.DONE, sender.unlockAt("2027-01-18T07:05"))
        sender.unlockAt("2027-01-18T09:00")
        sender.unlockAt("2027-01-19T01:30")
        assertEquals(1, server.requestCount)
        assertBody(sequence = 1, deadline = "2027-01-19T08:45")

        sender.unlockAt("2027-01-19T07:10")
        assertEquals(2, server.requestCount)
        assertBody(sequence = 2, deadline = "2027-01-20T08:45")
        assertNull(store.state.value.pendingActivityEpochMillis)
        assertEquals(at("2027-01-20T08:45").toEpochMilli(), store.state.value.sentDeadlineEpochMillis)
    }

    @Test
    fun `nothing is sent without consent, registration, elder role or usual day`() = runBlocking {
        mayCollect = false
        sender().unlockAt("2027-01-18T07:05")
        mayCollect = true

        usualDay = null
        sender().unlockAt("2027-01-18T07:05")
        usualDay = untilEight

        sessions.session.value = DeviceSession("p2", ProfileRole.CAREGIVER, "Priya", "secret")
        sender().unlockAt("2027-01-18T07:05")

        sessions.session.value = null
        sender().unlockAt("2027-01-18T07:05")

        assertEquals(0, server.requestCount)
        assertEquals(HeartbeatState(), store.state.value)
    }

    @Test
    fun `nothing is sent while consent is being withdrawn`() = runBlocking {
        sessions.markWithdrawing()

        assertEquals(HeartbeatOutcome.DONE, sender().unlockAt("2027-01-18T07:05"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a failed heartbeat is repeated with a higher number and the same deadline`() = runBlocking {
        answer(502, 204)
        val sender = sender()
        assertEquals(HeartbeatOutcome.RETRY_LATER, sender.unlockAt("2027-01-18T07:05"))
        assertBody(sequence = 1, deadline = "2027-01-19T08:45")

        // The next elder's day has begun, but nobody has used the phone.
        now = at("2027-01-19T05:00")
        assertEquals(HeartbeatOutcome.DONE, sender.sendPending())

        assertBody(sequence = 2, deadline = "2027-01-19T08:45")
        assertEquals(at("2027-01-18T07:05").toEpochMilli(), store.state.value.sentActivityEpochMillis)
    }

    @Test
    fun `a retry that comes too late is dropped instead of inventing activity`() = runBlocking {
        answer(502)
        val sender = sender()
        sender.unlockAt("2027-01-18T07:05")

        now = at("2027-01-19T08:45")
        assertEquals(HeartbeatOutcome.DONE, sender.sendPending())

        assertEquals(1, server.requestCount)
        assertNull(store.state.value.pendingActivityEpochMillis)
        assertNull(store.state.value.sentActivityEpochMillis)
    }

    @Test
    fun `a retry never sends anything after a successful heartbeat`() = runBlocking {
        answer(204)
        val sender = sender()
        sender.unlockAt("2027-01-18T07:05")

        now = at("2027-01-19T07:00")
        assertEquals(HeartbeatOutcome.DONE, sender.sendPending())

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `the next unlock repeats a failed heartbeat at once`() = runBlocking {
        answer(502, 204)
        val sender = sender()
        sender.unlockAt("2027-01-18T07:05")

        assertEquals(HeartbeatOutcome.DONE, sender.unlockAt("2027-01-18T07:20"))

        assertEquals(2, server.requestCount)
    }

    @Test
    fun `an unlock and a retry at the same time send one heartbeat`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204).setHeadersDelay(200, TimeUnit.MILLISECONDS))
        answer(204)
        val sender = sender()
        now = at("2027-01-18T07:05")

        listOf(
            async { sender.onActivity(now.toEpochMilli()) },
            async { sender.onActivity(now.toEpochMilli()) },
            async { sender.sendPending() },
        ).awaitAll()

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a refused token ends the registration without retries`() = runBlocking {
        answer(401)

        assertEquals(HeartbeatOutcome.DONE, sender().unlockAt("2027-01-18T07:05"))

        assertNull(sessions.session.value)
    }

    @Test
    fun `a new registration reports the same day again and starts from one`() = runBlocking {
        answer(204, 204)
        sender().unlockAt("2027-01-18T07:05")
        nextBody()

        sessions.session.value = DeviceSession("p2", ProfileRole.ELDER, "Amma", "other")
        sender().unlockAt("2027-01-18T08:00")

        assertBody(sequence = 1, deadline = "2027-01-19T08:45")
        assertEquals("p2", store.state.value.profileId)
    }

    @Test
    fun `the state survives a restart of the app`() = runBlocking {
        answer(204)
        sender().unlockAt("2027-01-18T07:05")

        sender().unlockAt("2027-01-18T12:00")

        assertEquals(1, server.requestCount)
    }
}
