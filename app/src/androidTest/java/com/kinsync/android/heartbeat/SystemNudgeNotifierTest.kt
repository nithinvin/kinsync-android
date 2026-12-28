package com.kinsync.android.heartbeat

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemNudgeNotifierTest {

    private val context = ApplicationProvider.getApplicationContext<KinSyncApplication>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifier = SystemNudgeNotifier(context)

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

    private fun titles(): List<String> = manager.activeNotifications
        .filter { it.notification.channelId == "kinsync_nudge" }
        .map { it.notification.extras.getString(Notification.EXTRA_TITLE).orEmpty() }

    /** Android shows and removes notifications a moment after the call. */
    private fun assertShown(vararg expected: Int) {
        val titles = expected.map(context::getString)
        val end = SystemClock.uptimeMillis() + 3_000
        while (titles() != titles && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertEquals(titles, titles())
    }

    @Test
    fun eachPhaseReplacesTheOneBefore() {
        notifier.show(NudgePhase.ASKING)
        assertShown(R.string.nudge_title)

        notifier.show(NudgePhase.MISSED)
        assertShown(R.string.nudge_missed_title)

        notifier.show(NudgePhase.NONE)
        assertShown()
    }

    @Test
    fun aQuestionCanBeAnsweredByATapAnywhere() {
        notifier.show(NudgePhase.ASKING)
        assertShown(R.string.nudge_title)

        val notification = manager.activeNotifications.single { it.notification.channelId == "kinsync_nudge" }.notification
        assertEquals(NudgeReceiver.confirmIntent(context), notification.contentIntent)
        assertEquals(NudgeReceiver.confirmIntent(context), notification.actions.single().actionIntent)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    }

    @Test
    fun thanksStaysAfterTheQuestionIsGone() {
        notifier.show(NudgePhase.ASKING)
        notifier.show(NudgePhase.NONE)
        notifier.showThanks(isDelivered = true)
        notifier.show(NudgePhase.NONE)

        assertShown(R.string.nudge_thanks_title)
    }
}
