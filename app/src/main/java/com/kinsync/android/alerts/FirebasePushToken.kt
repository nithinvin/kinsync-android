package com.kinsync.android.alerts

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Access to Firebase. Nothing here runs before the person has registered. */
object FirebasePushToken {
    private const val TAG = "FirebasePushToken"

    /** False in a build made without `google-services.json`; such a build gets no pushes. */
    fun isConfigured(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** This phone's push address, or null if Firebase cannot supply it now. The address is never logged. */
    suspend fun current(): String? {
        val messaging = FirebaseMessaging.getInstance()
        // Off in the manifest. From now on Firebase may renew the address by itself.
        messaging.isAutoInitEnabled = true
        return suspendCancellableCoroutine { continuation ->
            messaging.token.addOnCompleteListener { task ->
                if (!task.isSuccessful) Log.w(TAG, "No push address: ${task.exception?.javaClass?.simpleName}")
                continuation.resume(if (task.isSuccessful) task.result else null)
            }
        }
    }

    /** Gives the address up after the elder withdrew consent; tried once, because the backend deletes it too. */
    fun forget(context: Context) {
        if (!isConfigured(context)) return
        val messaging = FirebaseMessaging.getInstance()
        if (!messaging.isAutoInitEnabled) return
        messaging.isAutoInitEnabled = false
        messaging.deleteToken()
    }
}
