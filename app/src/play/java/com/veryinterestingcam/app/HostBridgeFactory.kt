package com.veryinterestingcam.app

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import com.veryinterestingcam.host.ActivePayloadInfo
import com.veryinterestingcam.host.HostBuildInfo
import com.veryinterestingcam.host.HotSwapController
import com.veryinterestingcam.host.ViCamPayloadEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Play-compliant bridge: compiles `:payload` directly into the APK with zero dynamic
 * classloading and zero sideload APK installation APIs.
 */
object HostBridgeFactory {
    fun create(application: Application, activity: ComponentActivity): ShellHostBridge {
        return PlayHostBridge(application, activity)
    }
}

private class PlayHostBridge(
    application: Application,
    activity: ComponentActivity
) : ShellHostBridge, HotSwapController {

    override val hostInfo: HostBuildInfo = buildHostInfo(application)

    private val _payloadGeneration = MutableStateFlow(0)
    override val payloadGeneration: StateFlow<Int> = _payloadGeneration.asStateFlow()

    private val _activePayloadInfo = MutableStateFlow(
        ActivePayloadInfo(
            payloadId = "play-builtin",
            versionName = hostInfo.shellVersionName,
            buildNumber = hostInfo.shellVersionCode,
            branch = hostInfo.shellBranch,
            commitSha = hostInfo.shellCommitSha,
            builtAtUtc = hostInfo.shellBuildTimeUtc,
            isBuiltIn = true
        )
    )
    override val activePayloadInfo: StateFlow<ActivePayloadInfo> = _activePayloadInfo.asStateFlow()

    private val entryPoint: ViCamPayloadEntryPoint = PayloadEntryPointImpl().also {
        it.onAttach(activity, this)
    }
    override val activeEntryPoint: StateFlow<ViCamPayloadEntryPoint> = MutableStateFlow(entryPoint).asStateFlow()

    override fun onHostResume() {}
    override fun onHostPause() {}
    override fun onHostDestroy() {}
    override fun markCurrentBootHealthy() {}
    override fun handleUncaughtException(throwable: Throwable) {}

    override fun checkAndStageReleaseHotUpdate(onResult: (updatedOrStaged: Boolean, message: String) -> Unit) {
        onResult(false, "Updates are delivered via Google Play (Live Config & GLSL still sync silently)")
    }

    override fun applyPendingReleaseNow(): Boolean = false

    override fun hotSwapToDebugBranch(
        branch: String,
        manifestJson: String,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        onResult(false, "Branch hot-swapping is disabled in the Google Play build")
    }

    override fun resetToBuiltInPayload() {}
    override fun clearRollbackNotice() {}

    override fun triggerSilentShellUpdate(
        apkUrl: String,
        sha256: String,
        sizeBytes: Long,
        versionName: String,
        versionCode: Long,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        onResult(false, "Self-install updates are disabled in the Google Play build")
    }

    override fun canInstallPackages(): Boolean = false
    override fun openUnknownSourcesSettings() {}

    companion object {
        private fun buildHostInfo(application: Application): HostBuildInfo {
            val (code, name) = try {
                val pm = application.packageManager
                val pkg = application.packageName
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                vCode to (info.versionName ?: BuildConfig.VERSION_NAME)
            } catch (_: Throwable) {
                BuildConfig.VERSION_CODE.toLong() to BuildConfig.VERSION_NAME
            }
            return HostBuildInfo(
                isDebug = BuildConfig.DEBUG,
                isPlayFlavor = true,
                packageName = application.packageName,
                shellAbiVersion = BuildConfig.SHELL_ABI_VERSION,
                shellVersionCode = code,
                shellVersionName = name,
                shellBranch = BuildConfig.BUILD_BRANCH,
                shellCommitSha = BuildConfig.BUILD_COMMIT_SHA,
                shellBuildTimeUtc = BuildConfig.BUILD_TIME_UTC
            )
        }
    }
}
