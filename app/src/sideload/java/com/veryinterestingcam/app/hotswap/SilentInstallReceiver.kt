package com.veryinterestingcam.app.hotswap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * Handles results from [SilentPackageInstaller.commitSilentSelfUpdate].
 * Launches confirmation intent ONLY if the OS explicitly returns `STATUS_PENDING_USER_ACTION`.
 */
class SilentInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmIntent)
                    } catch (_: Throwable) {
                        // Safe no-op if OS blocks background start
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // System finishes swap and delivers MY_PACKAGE_REPLACED
            }
            else -> {
                // Failure details logged only in memory/status listener if attached
            }
        }
    }
}
