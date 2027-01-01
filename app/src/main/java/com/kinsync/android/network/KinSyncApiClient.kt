package com.kinsync.android.network

import com.kinsync.android.alerts.FamilyAlert
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.LastActive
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
 * Registration, pairing, heartbeat, last active and alert calls of kinsync-api (kinsync-docs
 * `design/api-contract.md` §4). Sends a role, a name, pairing codes, the next check-in deadline, the time
 * the phone was last used and a push address, never other activity data (NFR-1), and logs nothing. As with
 * [HealthApiClient], the caller must pass an `https://` [baseUrl].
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
            val elder = json.getJSONObject("elder")
            LinkedPerson(
                pairingId = json.getString("pairing_id"),
                profileId = elder.getString("id"),
                displayName = elder.getString("display_name"),
            )
        }

    /** The caller's linked people, oldest pairing first. */
    suspend fun listPairings(token: String): ApiResult<List<LinkedPerson>> =
        execute(Request.Builder().url("$baseUrl/pairings").get().authorizedWith(token)) { json ->
            val pairings = json.getJSONArray("pairings")
            List(pairings.length()) { index ->
                parseLinkedPerson(pairings.getJSONObject(index))
            }
        }

    private fun parseLinkedPerson(json: JSONObject): LinkedPerson {
        val profile = json.getJSONObject("profile")
        return LinkedPerson(
            pairingId = json.getString("id"),
            profileId = profile.getString("id"),
            displayName = profile.getString("display_name"),
            lastActive = json.optJSONObject("last_active")?.let { lastActive ->
                LastActive(
                    at = Instant.parse(lastActive.getString("at")),
                    reportedAt = Instant.parse(lastActive.getString("reported_at")),
                )
            },
            lastCheckedAt = json.textOrNull("last_checked_at")?.let(Instant::parse),
        )
    }

    /** Reports activity: the backend expects the next sign of it by [nextDeadline] (FR-7.2). */
    suspend fun sendHeartbeat(token: String, sequence: Long, nextDeadline: Instant): ApiResult<Unit> {
        val body = JSONObject()
            .put("sequence", sequence)
            .put("next_deadline_at", nextDeadline.toString())
        return executeWithoutAnswer(post("/heartbeat", body).authorizedWith(token))
    }

    /** Says when the phone was last used. Never changes a deadline or an alert (FR-9.6). */
    suspend fun reportLastActive(token: String, lastActiveAt: Instant): ApiResult<Unit> {
        val body = JSONObject().put("last_active_at", lastActiveAt.toString()).toString().toRequestBody(JSON)
        return executeWithoutAnswer(Request.Builder().url("$baseUrl/last-active").put(body).authorizedWith(token))
    }

    /** Deletes the stored time (FR-9.4). */
    suspend fun deleteLastActive(token: String): ApiResult<Unit> =
        executeWithoutAnswer(Request.Builder().url("$baseUrl/last-active").delete().authorizedWith(token))

    /** Lets the backend ask the elder's phone (FR-9.3). Returns the time of the request. */
    suspend fun requestLastActive(token: String, elderId: String): ApiResult<Instant> =
        execute(post("/last-active/$elderId/check", body = null).authorizedWith(token)) { json ->
            Instant.parse(json.getString("requested_at"))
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
