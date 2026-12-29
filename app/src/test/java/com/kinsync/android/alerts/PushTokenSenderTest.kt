package com.kinsync.android.alerts

import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PushTokenSenderTest {

    private lateinit var server: MockWebServer
    private var tokenRequests = 0

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sender(role: ProfileRole?, fcmToken: String? = "abc:123") = PushTokenSender(
        PairingRepository(
            KinSyncApiClient(server.url("/").toString().removeSuffix("/")),
            FakeSessionStore(role?.let { DeviceSession("p1", it, "Name", "secret") }),
        ),
    ) {
        tokenRequests++
        fcmToken
    }

    @Test
    fun `caregiver's address is sent`() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(PushTokenOutcome.DONE, sender(ProfileRole.CAREGIVER).send())

        assertEquals("""{"fcm_token":"abc:123"}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `an elder's or unregistered phone never contacts Firebase`() = runTest {
        assertEquals(PushTokenOutcome.DONE, sender(ProfileRole.ELDER).send())
        assertEquals(PushTokenOutcome.DONE, sender(null).send())

        assertEquals(0, tokenRequests)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `no address yet is tried again`() = runTest {
        assertEquals(PushTokenOutcome.RETRY_LATER, sender(ProfileRole.CAREGIVER, fcmToken = null).send())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `backend errors are tried again`() = runTest {
        listOf(422, 500, 502).forEach { status ->
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals(PushTokenOutcome.RETRY_LATER, sender(ProfileRole.CAREGIVER).send())
        }
    }

    @Test
    fun `a deleted profile is not tried again`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        assertEquals(PushTokenOutcome.DONE, sender(ProfileRole.CAREGIVER).send())
    }
}
