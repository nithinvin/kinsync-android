package com.kinsync.android.alerts

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.lastactive.LastActiveOutcome
import com.kinsync.android.lastactive.LastActiveWorker
import com.kinsync.android.pairing.ProfileRole
import kotlinx.coroutines.runBlocking

/**
 * Called by Firebase for a new push address, for an alert that arrives while KinSync is on screen, and for
 * the silent "Check now" request, also while KinSync is closed (api-contract.md §5).
 */
class FamilyMessagingService : FirebaseMessagingService() {
    private val container by lazy { (application as KinSyncApplication).container }

    private val isCaregiver: Boolean
        get() = container.pairingRepository.session.value?.role == ProfileRole.CAREGIVER

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data[KEY_TYPE] == TYPE_LAST_ACTIVE_REQUEST) {
            answerLastActiveRequest()
            return
        }
        val alertId = message.data[KEY_ALERT_ID] ?: return
        val title = message.notification?.title ?: return
        if (!isCaregiver) return
        container.alertNotifier.show(alertId, title, message.notification?.body.orEmpty())
    }

    /** The sender decides whether this phone is to get pushes at all. */
    override fun onNewToken(token: String) = PushTokenWorker.enqueue(applicationContext)

    /**
     * Firebase calls this on a background thread and keeps the phone awake only until it returns, so the
     * answer is sent right here. The elder sees and hears nothing.
     */
    private fun answerLastActiveRequest() {
        val outcome = runBlocking { container.lastActiveSender.sync() }
        if (outcome == LastActiveOutcome.RETRY_LATER) {
            LastActiveWorker.syncNow(applicationContext)
        }
    }

    private companion object {
        const val KEY_ALERT_ID = "alert_id"
        const val KEY_TYPE = "type"
        const val TYPE_LAST_ACTIVE_REQUEST = "last_active_request"
    }
}
