package com.kinsync.android.lastactive

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager

/** Asks Android whether somebody is using the phone at this moment. */
object PhoneInUse {
    /** A screen that lights up by itself, for example for a message, still shows the lock screen. */
    fun isInUse(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java)
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        return powerManager.isInteractive && !keyguardManager.isKeyguardLocked
    }
}
