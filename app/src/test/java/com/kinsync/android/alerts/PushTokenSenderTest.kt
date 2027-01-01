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

    private fun sender(
        role: ProfileRole?,
        fcmToken: String? = "abc:123",
        mayCollect: Boolean = false,
        isWithdrawing: Boolean = false,
    ): PushTokenSender {
        val sessions = FakeSessionStore(role?.let { DeviceSession("p1", it, "Name", "secret") })
        sessions.isWithdrawing.value = isWithdrawing
        return PushTokenSender(
            repository = PairingRepository(KinSyncApiClient(server.url("/").toString().removeSuffix("/")), sessions),
            currentToken = {
                tokenRequests++
                fcmToken
            },
            mayCollect = { mayCollect },
        )
    }

    @Test
    fun `caregiver's address is sent`() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(PushTokenOutcome.DONE, sender(ProfileRole.CAREGIVER).send())

        assertEquals("""{"fcm_token":"abc:123"}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `the address of an elder who agreed is sent`() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        sender(ProfileRole.ELDER, mayCollect = true).send()

        assertEquals("""{"fcm_token":"abc:123"}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `without consent or registration Firebase is not contacted`() = runTest {
        assertEquals(PushTokenOutcome.DONE, sender(ProfileRole.ELDER, mayCollect = false).send())
        sender(ProfileRole.ELDER, mayCollect = true, isWithdrawing = true).send()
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
