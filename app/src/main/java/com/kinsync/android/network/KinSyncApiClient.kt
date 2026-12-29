package com.kinsync.android.network

import com.kinsync.android.alerts.FamilyAlert
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingCode
import com.kinsync.android.pairing.ProfileRole
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/**
 * Registration, pairing, heartbeat and alert calls of kinsync-api (kinsync-docs
 * `design/api-contract.md` §4). Sends a role, a name, pairing codes, the next check-in deadline and a
 * caregiver's push address, never activity data (NFR-1), and logs nothing. As with [HealthApiClient], the caller must pass an `https://` [baseUrl].
 */
class KinSyncApiClient(
    private val baseUrl: String,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    suspend fun register(role: ProfileRole, displayName: String): ApiResult<DeviceSession> {
        val body = JSONObject()
            .put("role", role.apiName)
            .put("display_name", displayName)
        return execute(post("/devices/register", body)) { json ->
            DeviceSession(
                profileId = json.getString("profile_id"),
                role = role,
                displayName = displayName,
                token = json.getString("token"),
            )
        }
    }

    suspend fun createPairingCode(token: String): ApiResult<PairingCode> =
        execute(post("/pair", body = null).authorizedWith(token)) { json ->
            PairingCode(
                code = json.getString("code"),
                expiresAt = Instant.parse(json.getString("expires_at")),
            )
        }

    /** Links the caregiver to the elder who shows [code]. Returns that elder. */
    suspend fun redeemPairingCode(token: String, code: String): ApiResult<LinkedPerson> =
        execute(post("/pair/redeem", JSONObject().put("code", code)).authorizedWith(token)) { json ->
            LinkedPerson(
                pairingId = json.getString("pairing_id"),
                displayName = json.getJSONObject("elder").getString("display_name"),
            )
        }

    /** The caller's linked people, oldest pairing first. */
    suspend fun listPairings(token: String): ApiResult<List<LinkedPerson>> =
        execute(Request.Builder().url("$baseUrl/pairings").get().authorizedWith(token)) { json ->
            val pairings = json.getJSONArray("pairings")
            List(pairings.length()) { index ->
                val pairing = pairings.getJSONObject(index)
                LinkedPerson(
                    pairingId = pairing.getString("id"),
                    displayName = pairing.getJSONObject("profile").getString("display_name"),
                )
            }
        }

    /** Reports activity: the backend expects the next sign of it by [nextDeadline] (FR-7.2). */
    suspend fun sendHeartbeat(token: String, sequence: Long, nextDeadline: Instant): ApiResult<Unit> {
        val body = JSONObject()
            .put("sequence", sequence)
            .put("next_deadline_at", nextDeadline.toString())
        return executeWithoutAnswer(post("/heartbeat", body).authorizedWith(token))
    }

    /** Stores the address under which Firebase reaches this phone (FR-5.1). */
    suspend fun replacePushToken(token: String, fcmToken: String): ApiResult<Unit> {
        val body = JSONObject().put("fcm_token", fcmToken).toString().toRequestBody(JSON)
        return executeWithoutAnswer(
            Request.Builder().url("$baseUrl/devices/me/push-token").put(body).authorizedWith(token),
        )
    }

    /** The newest alerts of the caller's elders, either the open or the resolved ones. */
    suspend fun listAlerts(token: String, isOpen: Boolean): ApiResult<List<FamilyAlert>> {
        val status = if (isOpen) "open" else "resolved"
        val request = Request.Builder().url("$baseUrl/alerts?status=$status").get().authorizedWith(token)
        return execute(request) { json ->
            val alerts = json.getJSONArray("alerts")
            List(alerts.length()) { index -> parseAlert(alerts.getJSONObject(index)) }
        }
    }

    /** Resolves the alert for every caregiver (FR-6.3). */
    suspend fun resolveAlert(token: String, alertId: String): ApiResult<Unit> =
        executeWithoutAnswer(post("/alerts/$alertId/acknowledge", body = null).authorizedWith(token))

    private fun parseAlert(json: JSONObject) = FamilyAlert(
        id = json.getString("id"),
        elderName = json.getJSONObject("elder").getString("display_name"),
        createdAt = Instant.parse(json.getString("created_at")),
        activityResumedAt = json.textOrNull("activity_resumed_at")?.let(Instant::parse),
        resolvedAt = json.textOrNull("resolved_at")?.let(Instant::parse),
        resolvedBy = json.textOrNull("resolved_by"),
    )

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else getString(key)

    /** Deletes the caller's profile and everything linked to it (FR-7.3). */
    suspend fun deleteProfile(token: String): ApiResult<Unit> =
        executeWithoutAnswer(Request.Builder().url("$baseUrl/devices/me").delete().authorizedWith(token))

    private fun post(path: String, body: JSONObject?): Request.Builder {
        val requestBody: RequestBody = body?.toString()?.toRequestBody(JSON) ?: ByteArray(0).toRequestBody()
        return Request.Builder().url("$baseUrl$path").post(requestBody)
    }

    private fun Request.Builder.authorizedWith(token: String): Request.Builder =
        header("Authorization", "Bearer $token")

    private suspend fun <T> execute(request: Request.Builder, parse: (JSONObject) -> T): ApiResult<T> =
        executeRaw(request) { body -> parse(JSONObject(body)) }

    private suspend fun executeWithoutAnswer(request: Request.Builder): ApiResult<Unit> = executeRaw(request) { }

    private suspend fun <T> executeRaw(request: Request.Builder, parse: (String) -> T): ApiResult<T> =
        withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request.build()).execute().use { response ->
                    if (response.isSuccessful) {
                        ApiResult.Success(parse(response.body?.string().orEmpty()))
                    } else {
                        ApiResult.Failure(failureFor(response))
                    }
                }
            } catch (_: IOException) {
                ApiResult.Failure(ApiFailure.Unreachable)
            } catch (_: JSONException) {
                ApiResult.Failure(ApiFailure.Unexpected)
            } catch (_: DateTimeParseException) {
                ApiResult.Failure(ApiFailure.Unexpected)
            }
        }

    private fun failureFor(response: Response): ApiFailure = when (response.code) {
        401 -> ApiFailure.Unauthorized
        404 -> ApiFailure.NotFound
        409 -> ApiFailure.Conflict
        429 -> ApiFailure.TooManyRequests(response.header("Retry-After")?.toLongOrNull())
        // Sent by the reverse proxy while the API is being restarted, or by /pair (try again).
        502, 503, 504 -> ApiFailure.Unreachable
        else -> ApiFailure.Unexpected
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val CALL_TIMEOUT_SECONDS = 20L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // The API never redirects, so a token is never sent on to another address.
            .followRedirects(false)
            .build()
    }
}
