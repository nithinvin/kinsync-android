package com.kinsync.android.network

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
 * Registration and pairing calls of kinsync-api (kinsync-docs `design/api-contract.md` §4). Sends
 * a role, a name and pairing codes, never activity data (NFR-1), and logs nothing. As with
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

    private fun post(path: String, body: JSONObject?): Request.Builder {
        val requestBody: RequestBody = body?.toString()?.toRequestBody(JSON) ?: ByteArray(0).toRequestBody()
        return Request.Builder().url("$baseUrl$path").post(requestBody)
    }

    private fun Request.Builder.authorizedWith(token: String): Request.Builder =
        header("Authorization", "Bearer $token")

    private suspend fun <T> execute(request: Request.Builder, parse: (JSONObject) -> T): ApiResult<T> =
        withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request.build()).execute().use { response ->
                    if (response.isSuccessful) {
                        ApiResult.Success(parse(JSONObject(response.body?.string().orEmpty())))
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
