package com.kinsync.android.alerts

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kinsync.android.KinSyncApplication
import com.kinsync.android.pairing.ProfileRole

/** Called by Firebase for a new push address, and for a push that arrives while KinSync is on screen. */
class FamilyMessagingService : FirebaseMessagingService() {
    private val container by lazy { (application as KinSyncApplication).container }

    private val isCaregiver: Boolean
        get() = container.pairingRepository.session.value?.role == ProfileRole.CAREGIVER

    override fun onMessageReceived(message: RemoteMessage) {
        val alertId = message.data[KEY_ALERT_ID] ?: return
        val title = message.notification?.title ?: return
        if (!isCaregiver) return
        container.alertNotifier.show(alertId, title, message.notification?.body.orEmpty())
    }

    override fun onNewToken(token: String) {
        if (isCaregiver) PushTokenWorker.enqueue(applicationContext)
    }

    private companion object {
        const val KEY_ALERT_ID = "alert_id"
    }
}
