package com.kinsync.android.alerts

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kinsync.android.KinSyncApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlertNotifierTest {

    private val context = ApplicationProvider.getApplicationContext<KinSyncApplication>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifier = AlertNotifier(context)

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        manager.cancelAll()
    }

    @After
    fun removeNotifications() {
        manager.cancelAll()
    }

    private fun shown(): Map<String?, String> = manager.activeNotifications
        .filter { it.notification.channelId == AlertNotifier.CHANNEL_ID }
        .associate { it.tag to it.notification.extras.getString(Notification.EXTRA_TITLE).orEmpty() }

    /** Android shows and removes notifications a moment after the call. */
    private fun assertShown(vararg expected: Pair<String?, String>) {
        val end = SystemClock.uptimeMillis() + 3_000
        while (shown() != mapOf(*expected) && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertEquals(mapOf(*expected), shown())
    }

    @Test
    fun aRepeatedPushReplacesTheFirstOne() {
        notifier.show("a1", "Amma", "text")
        notifier.show("a1", "Amma again", "text")
        notifier.show("a2", "Appa", "text")

        assertShown("a1" to "Amma again", "a2" to "Appa")
    }

    @Test
    fun onlyResolvedAlertsAreRemoved() {
        notifier.show("a1", "Amma", "text")
        notifier.show("a2", "Appa", "text")

        notifier.cancel(listOf("a1", "unknown"))

        assertShown("a2" to "Appa")
    }

    @Test
    fun alertsAreAllowedToMakeASound() {
        notifier.createChannel()

        assertTrue(notifier.canNotify())
        val channel = manager.getNotificationChannel(AlertNotifier.CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    }
}
