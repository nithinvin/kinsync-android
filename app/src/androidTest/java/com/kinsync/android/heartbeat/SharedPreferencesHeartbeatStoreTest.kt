package com.kinsync.android.heartbeat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPreferencesHeartbeatStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = reset()

    @After
    fun tearDown() = reset()

    private fun reset() {
        context.getSharedPreferences("kinsync_heartbeat", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun newPhone_hasNothingSent() {
        assertEquals(HeartbeatState(), SharedPreferencesHeartbeatStore(context).state.value)
    }

    @Test
    fun savedState_survivesAppRestart() {
        val full = HeartbeatState("p1", 7, 100, 200, 300, isSentDeadlineRelaxed = true, unreportedActivityEpochMillis = 250)
        SharedPreferencesHeartbeatStore(context).save(full)

        assertEquals(full, SharedPreferencesHeartbeatStore(context).state.value)
    }

    @Test
    fun removedValues_staySoAfterAppRestart() {
        val store = SharedPreferencesHeartbeatStore(context)
        store.save(HeartbeatState("p1", 7, 100, 200, 300))
        val delivered = HeartbeatState("p1", 8, null, 100, 400)
        store.save(delivered)

        assertEquals(delivered, SharedPreferencesHeartbeatStore(context).state.value)
    }
}
