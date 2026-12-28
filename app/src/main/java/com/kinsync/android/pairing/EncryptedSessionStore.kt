package com.kinsync.android.pairing

import android.content.Context
import android.util.Base64
import android.util.Log
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Stores the registration in app-private preferences, encrypted by [KeystoreCipher] (NFR-4). */
class EncryptedSessionStore(
    context: Context,
    private val cipher: KeystoreCipher = KeystoreCipher(KEY_ALIAS),
) : SessionStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val state = MutableStateFlow(read())

    private val withdrawing = MutableStateFlow(prefs.getBoolean(KEY_IS_WITHDRAWING, false) && state.value != null)

    override val session: StateFlow<DeviceSession?> = state.asStateFlow()

    override val isWithdrawing: StateFlow<Boolean> = withdrawing.asStateFlow()

    override suspend fun save(session: DeviceSession): Unit = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put(FIELD_PROFILE_ID, session.profileId)
            .put(FIELD_ROLE, session.role.apiName)
            .put(FIELD_DISPLAY_NAME, session.displayName)
            .put(FIELD_TOKEN, session.token)
        val encrypted = cipher.encryptWithNewKey(json.toString().toByteArray())
        prefs.edit()
            .putString(KEY_SESSION, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .remove(KEY_IS_WITHDRAWING)
            .commit()
        withdrawing.value = false
        state.value = session
    }

    override suspend fun markWithdrawing(): Unit = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_IS_WITHDRAWING, true).commit()
        withdrawing.value = true
    }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY_SESSION).remove(KEY_IS_WITHDRAWING).commit()
        state.value = null
        withdrawing.value = false
        try {
            cipher.deleteKey()
        } catch (error: GeneralSecurityException) {
            // Harmless: the encrypted text is gone, and the next save makes a new key.
            Log.w(TAG, "Could not delete the session key", error)
        }
    }

    /** An unreadable registration counts as none: the phone then has to be registered again. */
    private fun read(): DeviceSession? {
        val stored = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            parse(String(cipher.decrypt(Base64.decode(stored, Base64.NO_WRAP))))
        } catch (error: GeneralSecurityException) {
            Log.w(TAG, "Could not decrypt the stored registration", error)
            null
        } catch (_: JSONException) {
            // The exception text could quote the content, so it is not logged.
            Log.w(TAG, "The stored registration is malformed")
            null
        } catch (_: IllegalArgumentException) {
            Log.w(TAG, "The stored registration is not valid Base64")
            null
        }
    }

    private fun parse(text: String): DeviceSession? {
        val json = JSONObject(text)
        val role = ProfileRole.fromApiName(json.getString(FIELD_ROLE)) ?: return null
        return DeviceSession(
            profileId = json.getString(FIELD_PROFILE_ID),
            role = role,
            displayName = json.getString(FIELD_DISPLAY_NAME),
            token = json.getString(FIELD_TOKEN),
        )
    }

    private companion object {
        const val TAG = "EncryptedSessionStore"
        const val PREFS_NAME = "kinsync_session"
        const val KEY_ALIAS = "kinsync_session_key"
        const val KEY_SESSION = "session"
        const val KEY_IS_WITHDRAWING = "is_withdrawing"
        const val FIELD_PROFILE_ID = "profile_id"
        const val FIELD_ROLE = "role"
        const val FIELD_DISPLAY_NAME = "display_name"
        const val FIELD_TOKEN = "token"
    }
}
