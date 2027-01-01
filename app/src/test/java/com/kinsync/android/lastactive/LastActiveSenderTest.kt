package com.kinsync.android.lastactive

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.heartbeat.FakeHeartbeatStore
import com.kinsync.android.heartbeat.HeartbeatSender
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LastActiveSenderTest {

    private lateinit var server: MockWebServer
    private var now = Instant.parse("2027-01-18T01:35:00.750Z")
    private var lastUse: Long? = Instant.parse("2027-01-18T01:30:00.250Z").toEpochMilli()
    private var mayCollect = true
    private val sessions = FakeSessionStore(DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret"))
    private val store = FakeSharingStore()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val repository by lazy {
        PairingRepository(KinSyncApiClient(server.url("/").toString().removeSuffix("/")), sessions)
    }

    private val sender by lazy {
        LastActiveSender(repository, store, lastPhoneUse = { lastUse }, mayCollect = { mayCollect }, now = { now })
    }

    private fun answer(vararg statuses: Int) = statuses.forEach {
        server.enqueue(MockResponse().setResponseCode(it))
    }

    private fun nextRequest(): RecordedRequest =
        checkNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "No request was sent" }

    @Test
    fun `only the time of the last use is sent, in whole seconds`() = runBlocking {
        answer(204)

        assertEquals(LastActiveOutcome.DONE, sender.sync())

        val request = nextRequest()
        assertEquals("PUT /last-active HTTP/1.1", request.requestLine)
        assertEquals("""{"last_active_at":"2027-01-18T01:30:00Z"}""", request.body.readUtf8())
    }

    @Test
    fun `nothing is sent without consent, an elder's registration or any use`() = runBlocking {
        mayCollect = false
        sender.sync()
        mayCollect = true

        lastUse = null
        sender.sync()
        lastUse = now.toEpochMilli()

        sessions.session.value = DeviceSession("p2", ProfileRole.CAREGIVER, "Priya", "secret")
        sender.sync()
        sessions.session.value = null
        sender.sync()

        sessions.session.value = DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret")
        sessions.markWithdrawing()
        sender.sync()

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `switching off deletes the time once and then sends nothing`() = runBlocking {
        answer(204)
        store.setSharing(false)

        sender.sync()
        sender.sync()

        assertEquals("DELETE /last-active HTTP/1.1", nextRequest().requestLine)
        assertEquals(1, server.requestCount)
        assertEquals(SharingState(isOn = false, isDeletionPending = false), store.state.value)
    }

    @Test
    fun `a failed deletion is repeated, also without consent`() = runBlocking {
        answer(502, 204)
        store.setSharing(false)
        mayCollect = false

        assertEquals(LastActiveOutcome.RETRY_LATER, sender.sync())
        assertTrue(store.state.value.isDeletionPending)

        assertEquals(LastActiveOutcome.DONE, sender.sync())
        assertFalse(store.state.value.isDeletionPending)
    }

    @Test
    fun `switching on again sends the time and deletes nothing`() = runBlocking {
        answer(204)
        store.setSharing(false)
        store.setSharing(true)

        sender.sync()

        assertEquals("PUT", nextRequest().method)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a deletion waits for an update in progress`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        answer(204)
        val update = async(Dispatchers.Default) { sender.sync() }
        assertEquals("PUT", nextRequest().method)

        store.setSharing(false)
        val deletion = async(Dispatchers.Default) { sender.sync() }

        assertEquals("DELETE", nextRequest().method)
        assertTrue("The update had not finished", update.isCompleted)
        deletion.await()
        assertFalse(store.state.value.isDeletionPending)
    }

    @Test
    fun `no connection is tried again, a removed registration is not`() = runBlocking {
        answer(502, 401)

        assertEquals(LastActiveOutcome.RETRY_LATER, sender.sync())
        assertEquals(LastActiveOutcome.DONE, sender.sync())
    }

    /** FR-9.6 and ADR-0008: a phone that reports by itself must not hide an emergency. */
    @Test
    fun `a day of hourly updates never delays the alert`() = runBlocking {
        val heartbeats = FakeHeartbeatStore()
        val heartbeatSender = HeartbeatSender(
            repository = repository,
            store = heartbeats,
            usualDay = { UsualDay(240, 20, 180, 300, 30, setOf(7)) },
            vacations = { emptyList() },
            mayCollect = { mayCollect },
            clock = { Clock.fixed(now, ZoneId.of("Asia/Kolkata")) },
        )
        answer(204)
        heartbeatSender.onActivity(now.toEpochMilli())
        assertEquals("POST /heartbeat HTTP/1.1", nextRequest().requestLine)
        val afterHeartbeat = heartbeats.state.value
        assertNotNull(afterHeartbeat.sentDeadlineEpochMillis)

        repeat(HOURS) {
            now += Duration.ofHours(1)
            answer(204)
            sender.sync()
            // A repeat of an undelivered heartbeat must find nothing to send either.
            heartbeatSender.sendPending()
            assertEquals("PUT /last-active HTTP/1.1", nextRequest().requestLine)
        }

        assertTrue(now.toEpochMilli() > checkNotNull(afterHeartbeat.sentDeadlineEpochMillis))
        assertEquals(afterHeartbeat, heartbeats.state.value)
        assertEquals(1 + HOURS, server.requestCount)
    }

    private companion object {
        /** Longer than the deadline is away. */
        const val HOURS = 30
    }
}
