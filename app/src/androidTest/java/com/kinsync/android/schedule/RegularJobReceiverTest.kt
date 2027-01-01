package com.kinsync.android.schedule

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RegularJobReceiverTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyJob_hasAnAlarmOfItsOwn() {
        val alarms = RegularJob.entries.map { RegularJobReceiver.pendingIntent(context, it) }

        assertEquals(RegularJob.entries.size, alarms.toSet().size)
    }

    @Test
    fun startingAgain_replacesTheAlarmOfTheSameJob() {
        RegularJob.entries.forEach { job ->
            assertEquals(
                RegularJobReceiver.pendingIntent(context, job),
                RegularJobReceiver.pendingIntent(context, job),
            )
        }
    }
}
