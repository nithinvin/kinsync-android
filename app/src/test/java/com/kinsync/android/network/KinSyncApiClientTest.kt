package com.kinsync.android.network

import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingCode
import com.kinsync.android.pairing.ProfileRole
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class KinSyncApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: KinSyncApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = KinSyncApiClient(baseUrl = server.url("/").toString().removeSuffix("/"))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun answer(status: Int, body: String = "") {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }

    @Test
    fun `register sends only role and name and returns the session`() = runTest {
        answer(201, """{"profile_id":"p1","role":"elder","token":"secret"}""")

        val session = (client.register(ProfileRole.ELDER, "அம்மா") as ApiResult.Success).value

        assertEquals("p1", session.profileId)
        assertEquals(ProfileRole.ELDER, session.role)
        assertEquals("அம்மா", session.displayName)
        assertEquals("secret", session.token)
        val request = server.takeRequest()
        assertEquals("POST /devices/register HTTP/1.1", request.requestLine)
        assertNull(request.getHeader("Authorization"))
        val body = JSONObject(request.body.readUtf8())
        assertEquals(setOf("role", "display_name"), body.keySet())
        assertEquals("elder", body.getString("role"))
        assertEquals("அம்மா", body.getString("display_name"))
    }

    @Test
    fun `session text never contains the token or the name`() = runTest {
        answer(201, """{"profile_id":"p1","role":"elder","token":"secret"}""")

        val text = client.register(ProfileRole.ELDER, "Amma").toString()

        assertFalse(text.contains("secret"))
        assertFalse(text.contains("Amma"))
    }

    @Test
    fun `createPairingCode sends the token without a body and keeps leading zeros`() = runTest {
        answer(201, """{"code":"042917","expires_at":"2027-01-20T03:25:00.123456Z"}""")

        val result = client.createPairingCode("secret")

        val expected = PairingCode("042917", Instant.parse("2027-01-20T03:25:00.123456Z"))
        assertEquals(ApiResult.Success(expected), result)
        val request = server.takeRequest()
        assertEquals("POST /pair HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals(0L, request.bodySize)
    }

    @Test
    fun `redeemPairingCode sends the code as text and returns the elder`() = runTest {
        answer(200, """{"pairing_id":"x1","elder":{"id":"e1","display_name":"Amma"}}""")

        val result = client.redeemPairingCode("secret", "042917")

        assertEquals(ApiResult.Success(LinkedPerson("x1", "Amma")), result)
        val request = server.takeRequest()
        assertEquals("POST /pair/redeem HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals("""{"code":"042917"}""", request.body.readUtf8())
    }

    @Test
    fun `listPairings returns everyone in order`() = runTest {
        answer(
            200,
            """{"pairings":[
                {"id":"x1","profile":{"id":"c1","display_name":"Priya"},"paired_at":"2027-01-20T03:16:00Z"},
                {"id":"x2","profile":{"id":"c2","display_name":"Arun"},"paired_at":"2027-01-21T03:16:00Z"}]}""",
        )

        val result = client.listPairings("secret")

        assertEquals(ApiResult.Success(listOf(LinkedPerson("x1", "Priya"), LinkedPerson("x2", "Arun"))), result)
        assertEquals("GET /pairings HTTP/1.1", server.takeRequest().requestLine)
    }

    @Test
    fun `listPairings with nobody linked is an empty list`() = runTest {
        answer(200, """{"pairings":[]}""")

        assertEquals(ApiResult.Success(emptyList<LinkedPerson>()), client.listPairings("secret"))
    }

    @Test
    fun `status codes become failures the app can explain`() = runTest {
        val expected = mapOf(
            401 to ApiFailure.Unauthorized,
            403 to ApiFailure.Unexpected,
            404 to ApiFailure.NotFound,
            409 to ApiFailure.Conflict,
            422 to ApiFailure.Unexpected,
            429 to ApiFailure.TooManyRequests(null),
            500 to ApiFailure.Unexpected,
            502 to ApiFailure.Unreachable,
            503 to ApiFailure.Unreachable,
        )
        expected.forEach { (status, failure) ->
            answer(status, """{"detail":"x"}""")
            // OkHttp repeats a request once after "503, Retry-After: 0" only, so one answer is enough.
            assertEquals("status $status", ApiResult.Failure(failure), client.createPairingCode("secret"))
        }
    }

    @Test
    fun `too many requests keeps the waiting time`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "540"))

        assertEquals(
            ApiResult.Failure(ApiFailure.TooManyRequests(540)),
            client.redeemPairingCode("secret", "000000"),
        )
    }

    @Test
    fun `malformed answers are unexpected and do not crash`() = runTest {
        val malformed = listOf(
            "",
            "<html>",
            """{"code":"042917"}""",
            """{"code":"042917","expires_at":"soon"}""",
        )
        malformed.forEach { body ->
            answer(201, body)
            assertEquals(body, ApiResult.Failure(ApiFailure.Unexpected), client.createPairingCode("secret"))
        }
    }

    @Test
    fun `a redirect is not followed, so the token stays with the backend`() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere")))

        assertEquals(ApiResult.Failure(ApiFailure.Unexpected), client.listPairings("secret"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `no server is unreachable`() = runTest {
        server.shutdown()

        assertEquals(ApiResult.Failure(ApiFailure.Unreachable), client.listPairings("secret"))
    }

    @Test
    fun `sendHeartbeat sends only number and deadline and needs no answer body`() = runTest {
        answer(204)

        val result = client.sendHeartbeat("secret", 17, Instant.parse("2027-01-21T03:15:00Z"))

        assertEquals(ApiResult.Success(Unit), result)
        val request = server.takeRequest()
        assertEquals("POST /heartbeat HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        val body = JSONObject(request.body.readUtf8())
        assertEquals(setOf("sequence", "next_deadline_at"), body.keySet())
        assertEquals(17, body.getInt("sequence"))
        assertEquals("2027-01-21T03:15:00Z", body.getString("next_deadline_at"))
    }
}
