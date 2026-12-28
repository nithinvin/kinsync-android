package com.kinsync.android.pairing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the real Keystore, but resets the app's stored registration: run on an emulator only. */
@RunWith(AndroidJUnit4::class)
class EncryptedSessionStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("kinsync_session", Context.MODE_PRIVATE)
    private val session = DeviceSession("p1", ProfileRole.ELDER, "அம்மா", "secret-token")

    @Before
    fun setUp() = reset()

    @After
    fun tearDown() = reset()

    private fun reset() {
        prefs.edit().clear().commit()
        deleteKey()
    }

    private fun deleteKey() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        keyStore.deleteEntry("kinsync_session_key")
    }

    @Test
    fun newPhone_hasNoSession() {
        assertNull(EncryptedSessionStore(context).session.value)
    }

    @Test
    fun savedSession_survivesAppRestart() = runTest {
        EncryptedSessionStore(context).save(session)

        assertEquals(session, EncryptedSessionStore(context).session.value)
    }

    @Test
    fun storedText_containsNoSecret() = runTest {
        EncryptedSessionStore(context).save(session)

        val stored = prefs.all.values.joinToString()
        assertFalse(stored.contains("secret-token"))
        val decoded = String(android.util.Base64.decode(stored, android.util.Base64.NO_WRAP), Charsets.ISO_8859_1)
        assertFalse(decoded.contains("secret-token"))
    }

    @Test
    fun savingAgain_replacesTheSession() = runTest {
        val store = EncryptedSessionStore(context)
        store.save(session)
        store.save(session.copy(token = "newer"))

        assertEquals("newer", EncryptedSessionStore(context).session.value?.token)
    }

    @Test
    fun clear_removesTheSession() = runTest {
        val store = EncryptedSessionStore(context)
        store.save(session)

        store.clear()

        assertNull(store.session.value)
        assertNull(EncryptedSessionStore(context).session.value)
    }

    @Test
    fun lostKey_countsAsNotRegisteredAndCanBeReplaced() = runTest {
        EncryptedSessionStore(context).save(session)
        deleteKey()

        val store = EncryptedSessionStore(context)
        assertNull(store.session.value)
        store.save(session)

        assertEquals(session, EncryptedSessionStore(context).session.value)
    }

    @Test
    fun changedOrMalformedText_countsAsNotRegistered() {
        listOf("", "AAAA", "not base64!", "A".repeat(200)).forEach { stored ->
            prefs.edit().putString("session", stored).commit()

            assertNull(EncryptedSessionStore(context).session.value)
        }
    }

    @Test
    fun withdrawal_isRememberedUntilCleared() = runTest {
        val store = EncryptedSessionStore(context)
        store.save(session)
        store.markWithdrawing()

        val restarted = EncryptedSessionStore(context)
        assertEquals(true, restarted.isWithdrawing.value)
        assertEquals(session, restarted.session.value)

        restarted.clear()
        assertFalse(restarted.isWithdrawing.value)
        assertFalse(EncryptedSessionStore(context).isWithdrawing.value)
    }

    @Test
    fun newRegistration_isNotWithdrawing() = runTest {
        val store = EncryptedSessionStore(context)
        store.save(session)
        store.markWithdrawing()

        store.save(session.copy(token = "newer"))

        assertFalse(store.isWithdrawing.value)
        assertFalse(EncryptedSessionStore(context).isWithdrawing.value)
    }
}
