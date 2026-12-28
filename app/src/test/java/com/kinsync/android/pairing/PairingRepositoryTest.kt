package com.kinsync.android.pairing

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.network.KinSyncApiClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PairingRepositoryTest {

    private lateinit var server: MockWebServer
    private val registered = DeviceSession("p1", ProfileRole.CAREGIVER, "Priya", "secret")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun repository(store: SessionStore) =
        PairingRepository(KinSyncApiClient(server.url("/").toString().removeSuffix("/")), store)

    private fun answer(status: Int, body: String = "{}") {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }

    @Test
    fun `register keeps the session`() = runTest {
        answer(201, """{"profile_id":"p1","role":"caregiver","token":"secret"}""")
        val repository = repository(FakeSessionStore())

        assertEquals(ApiResult.Success(Unit), repository.register(ProfileRole.CAREGIVER, "Priya"))
        assertEquals(registered, repository.session.value)
    }

    @Test
    fun `failed registration keeps nothing`() = runTest {
        answer(500)
        val repository = repository(FakeSessionStore())

        assertEquals(
            ApiResult.Failure(ApiFailure.Unexpected),
            repository.register(ProfileRole.CAREGIVER, "Priya"),
        )
        assertNull(repository.session.value)
    }

    @Test
    fun `register reports a phone that cannot store the token`() = runTest {
        answer(201, """{"profile_id":"p1","role":"caregiver","token":"secret"}""")
        val repository = repository(FakeSessionStore(canSave = false))

        assertEquals(
            ApiResult.Failure(ApiFailure.Unexpected),
            repository.register(ProfileRole.CAREGIVER, "Priya"),
        )
        assertNull(repository.session.value)
    }

    @Test
    fun `calls without a registration are refused without contacting the backend`() = runTest {
        val repository = repository(FakeSessionStore())

        assertEquals(ApiResult.Failure(ApiFailure.Unauthorized), repository.listPairings())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a refused token removes the registration`() = runTest {
        answer(401)
        val repository = repository(FakeSessionStore(registered))

        assertEquals(ApiResult.Failure(ApiFailure.Unauthorized), repository.listPairings())
        assertNull(repository.session.value)
    }

    @Test
    fun `other failures keep the registration`() = runTest {
        val repository = repository(FakeSessionStore(registered))
        listOf(403, 404, 409, 429, 500, 502).forEach { status ->
            answer(status)
            repository.redeemPairingCode("000000")
        }

        assertEquals(registered, repository.session.value)
    }

    @Test
    fun `withdrawal without a registration has nothing to do`() = runTest {
        val repository = repository(FakeSessionStore())

        assertEquals(false, repository.startWithdrawal())
        assertEquals(false, repository.isWithdrawing.value)
    }

    @Test
    fun `withdrawal deletes the profile and then the registration`() = runTest {
        answer(204, "")
        val repository = repository(FakeSessionStore(registered))

        assertEquals(true, repository.startWithdrawal())
        assertEquals(true, repository.isWithdrawing.value)
        assertEquals(ApiResult.Success(Unit), repository.withdraw())

        val request = server.takeRequest()
        assertEquals("DELETE /devices/me HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertNull(repository.session.value)
        assertEquals(false, repository.isWithdrawing.value)
    }

    @Test
    fun `withdrawal that fails keeps the token for the next try`() = runTest {
        val repository = repository(FakeSessionStore(registered))
        repository.startWithdrawal()
        listOf(500, 502, 429).forEach { status ->
            answer(status)
            assertEquals(true, repository.withdraw() is ApiResult.Failure)
        }

        assertEquals(registered, repository.session.value)
        assertEquals(true, repository.isWithdrawing.value)
    }

    @Test
    fun `withdrawal of an already deleted profile is a success`() = runTest {
        answer(401)
        val repository = repository(FakeSessionStore(registered))
        repository.startWithdrawal()

        assertEquals(ApiResult.Success(Unit), repository.withdraw())
        assertNull(repository.session.value)
        assertEquals(false, repository.isWithdrawing.value)
    }
}
