package com.kinsync.android.network

import com.kinsync.android.alerts.FamilyAlert
import com.kinsync.android.pairing.LastActive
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

        assertEquals(ApiResult.Success(LinkedPerson("x1", "e1", "Amma")), result)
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

        val expected = listOf(LinkedPerson("x1", "c1", "Priya"), LinkedPerson("x2", "c2", "Arun"))
        assertEquals(ApiResult.Success(expected), result)
        assertEquals("GET /pairings HTTP/1.1", server.takeRequest().requestLine)
    }

    @Test
    fun `listPairings reads the last active time and the last check`() = runTest {
        answer(
            200,
            """{"pairings":[
                {"id":"x1","profile":{"id":"e1","display_name":"Amma"},"paired_at":"2027-01-20T03:16:00Z",
                 "last_active":{"at":"2027-01-21T08:35:00Z","reported_at":"2027-01-21T09:02:10Z"},
                 "last_checked_at":"2027-01-21T08:40:00Z"},
                {"id":"x2","profile":{"id":"e2","display_name":"Appa"},"paired_at":"2027-01-21T03:16:00Z",
                 "last_active":null,"last_checked_at":null}]}""",
        )

        val expected = listOf(
            LinkedPerson(
                pairingId = "x1",
                profileId = "e1",
                displayName = "Amma",
                lastActive = LastActive(
                    at = Instant.parse("2027-01-21T08:35:00Z"),
                    reportedAt = Instant.parse("2027-01-21T09:02:10Z"),
                ),
                lastCheckedAt = Instant.parse("2027-01-21T08:40:00Z"),
            ),
            LinkedPerson("x2", "e2", "Appa"),
        )
        assertEquals(ApiResult.Success(expected), client.listPairings("secret"))
    }

    @Test
    fun `the last active time can be sent and deleted`() = runTest {
        answer(204)
        answer(204)

        client.reportLastActive("secret", Instant.parse("2027-01-21T08:35:00Z"))
        client.deleteLastActive("secret")

        val report = server.takeRequest()
        assertEquals("PUT /last-active HTTP/1.1", report.requestLine)
        assertEquals("Bearer secret", report.getHeader("Authorization"))
        assertEquals("""{"last_active_at":"2027-01-21T08:35:00Z"}""", report.body.readUtf8())
        assertEquals("DELETE /last-active HTTP/1.1", server.takeRequest().requestLine)
    }

    @Test
    fun `a check returns the time of the request`() = runTest {
        answer(202, """{"requested_at":"2027-01-21T08:40:00Z"}""")

        val result = client.requestLastActive("secret", "e1")

        assertEquals(ApiResult.Success(Instant.parse("2027-01-21T08:40:00Z")), result)
        assertEquals("POST /last-active/e1/check HTTP/1.1", server.takeRequest().requestLine)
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

    @Test
    fun `replacePushToken sends only the push address`() = runTest {
        answer(204)

        assertEquals(ApiResult.Success(Unit), client.replacePushToken("secret", "abc:123"))

        val request = server.takeRequest()
        assertEquals("PUT /devices/me/push-token HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals("""{"fcm_token":"abc:123"}""", request.body.readUtf8())
    }

    @Test
    fun `listAlerts reads open and resolved alerts`() = runTest {
        answer(
            200,
            """{"alerts":[
                {"id":"a1","elder":{"id":"e1","display_name":"அம்மா"},"alert_type":"no_activity",
                 "status":"open","created_at":"2027-01-21T03:15:40Z","activity_resumed_at":null,
                 "resolved_at":null,"resolved_by":null},
                {"id":"a2","elder":{"id":"e1","display_name":"Amma"},"alert_type":"no_activity",
                 "status":"resolved","created_at":"2027-01-20T03:15:40Z",
                 "activity_resumed_at":"2027-01-20T04:00:00Z","resolved_at":"2027-01-20T04:05:00Z",
                 "resolved_by":"Priya"}]}""",
        )

        val result = client.listAlerts("secret", isOpen = true)

        val expected = listOf(
            FamilyAlert("a1", "அம்மா", Instant.parse("2027-01-21T03:15:40Z")),
            FamilyAlert(
                id = "a2",
                elderName = "Amma",
                createdAt = Instant.parse("2027-01-20T03:15:40Z"),
                activityResumedAt = Instant.parse("2027-01-20T04:00:00Z"),
                resolvedAt = Instant.parse("2027-01-20T04:05:00Z"),
                resolvedBy = "Priya",
            ),
        )
        assertEquals(ApiResult.Success(expected), result)
        val request = server.takeRequest()
        assertEquals("GET /alerts?status=open HTTP/1.1", request.requestLine)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
    }

    @Test
    fun `listAlerts asks for resolved alerts and may be empty`() = runTest {
        answer(200, """{"alerts":[]}""")

        assertEquals(ApiResult.Success(emptyList<FamilyAlert>()), client.listAlerts("secret", isOpen = false))
        assertEquals("GET /alerts?status=resolved HTTP/1.1", server.takeRequest().requestLine)
    }

    @Test
    fun `malformed alerts are unexpected`() = runTest {
        listOf(
            "",
            """{"alerts":null}""",
            """{"alerts":[{}]}""",
            """{"alerts":[{"id":"a1","elder":{"display_name":"Amma"},"created_at":"yesterday"}]}""",
        ).forEach { body ->
            answer(200, body)
            assertEquals(body, ApiResult.Failure(ApiFailure.Unexpected), client.listAlerts("secret", isOpen = true))
        }
    }

    @Test
    fun `resolveAlert names the alert in the address`() = runTest {
        answer(200, "{}")

        assertEquals(ApiResult.Success(Unit), client.resolveAlert("secret", "a1"))

        val request = server.takeRequest()
        assertEquals("POST /alerts/a1/acknowledge HTTP/1.1", request.requestLine)
        assertEquals(0L, request.bodySize)
    }
}
