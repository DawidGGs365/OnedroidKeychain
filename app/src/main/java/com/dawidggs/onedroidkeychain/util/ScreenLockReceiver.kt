package com.dawidggs.onedroidkeychain.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dawidggs.onedroidkeychain.LockState
import com.dawidggs.onedroidkeychain.util.security.InstallIdManager

/**
 * Receives ACTION_SCREEN_OFF and ACTION_USER_PRESENT broadcasts.
 *
 * When the screen turns off, the app is locked by posting to the global
 * LockState singleton. The ViewModel observes this state and updates the UI.
 * When the user unlocks the screen (USER_PRESENT), the lock screen is shown
 * so the user must re-authenticate.
 */
class ScreenLockReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!InstallIdManager.isLockOnScreenOff(context)) return

        when (intent.action) {
            Intent.ACTION_SCREEN_OFF -> {
                // Lock the app immediately
                LockState.lock()
            }
            Intent.ACTION_USER_PRESENT -> {
                // Screen is unlocked – app still shows lock screen (already locked above)
                // We don't auto-unlock here; the user must authenticate in the UI
            }
        }
    }
}