package com.veryinterestingcam.app.hotswap

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.FileInputStream

/**
 * Silent Android 12+ (`API 31+`) `PackageInstaller` self-updater for rare `SHELL_ABI_VERSION` bumps.
 * Falls back cleanly to `STATUS_PENDING_USER_ACTION` handling on Android 8–11 or if the OS prompts.
 */
object SilentPackageInstaller {

    const val ACTION_INSTALL_RESULT = "com.veryinterestingcam.app.hotswap.INSTALL_RESULT"

    /** Pure policy check (testable on JVM). */
    fun isSilentSelfUpdateSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.S
    }

    fun canInstallPackages(context: Context): Boolean {
        return try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Throwable) {
            false
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun commitSilentSelfUpdate(context: Context, apkFile: File): Result<Int> {
        return try {
            val pi = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
                }
            }
            val sessionId = pi.createSession(params)
            val session = pi.openSession(sessionId)
            session.use { s ->
                s.openWrite("base.apk", 0L, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out)
                    }
                    s.fsync(out)
                }
                val callbackIntent = Intent(context, SilentInstallReceiver::class.java).apply {
                    action = ACTION_INSTALL_RESULT
                    putExtra("session_id", sessionId)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusPending = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                s.commit(statusPending.intentSender)
            }
            Result.success(sessionId)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
