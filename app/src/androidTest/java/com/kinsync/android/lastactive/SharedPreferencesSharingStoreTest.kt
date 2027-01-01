package com.kinsync.android.lastactive

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPreferencesSharingStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = reset()

    @After
    fun tearDown() = reset()

    private fun reset() {
        context.getSharedPreferences("kinsync_last_active", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun stateAfterRestart() = SharedPreferencesSharingStore(context).state.value

    @Test
    fun sharingIsOnAtFirst() {
        assertEquals(SharingState(isOn = true, isDeletionPending = false), stateAfterRestart())
    }

    @Test
    fun switchedOff_survivesAppRestartWithTheOpenDeletion() {
        SharedPreferencesSharingStore(context).setSharing(false)

        assertEquals(SharingState(isOn = false, isDeletionPending = true), stateAfterRestart())
    }

    @Test
    fun confirmedDeletion_keepsSharingOff() {
        val store = SharedPreferencesSharingStore(context)
        store.setSharing(false)
        store.confirmDeletion()

        assertEquals(SharingState(isOn = false, isDeletionPending = false), stateAfterRestart())
    }

    @Test
    fun switchedOnAgain_forgetsTheDeletion() {
        val store = SharedPreferencesSharingStore(context)
        store.setSharing(false)
        store.setSharing(true)

        assertEquals(SharingState(isOn = true, isDeletionPending = false), stateAfterRestart())
    }
}
