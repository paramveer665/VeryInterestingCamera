package com.veryinterestingcam.app.hotswap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Fires after Android completes a silent self-update (`MY_PACKAGE_REPLACED`).
 * Resets any stale hot-swap bundle pointers so the newly installed Shell boots its fresh built-in payload cleanly.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            try {
                HotSwapSlotStore(context.noBackupFilesDir).resetToBuiltIn()
            } catch (_: Throwable) {
                // Best effort cleanup
            }
        }
    }
}
