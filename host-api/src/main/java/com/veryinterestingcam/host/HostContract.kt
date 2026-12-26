package com.veryinterestingcam.host

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow

/**
 * Stable binary contract shared between the permanent Shell APK (:app) and
 * the hot-swappable feature payload (:payload).
 *
 * Bump [SHELL_ABI_VERSION] ONLY when this interface changes or when the Shell
 * requires new Android permissions, native libraries, or Gradle dependencies.
 */
object HostAbi {
    const val SHELL_ABI_VERSION: Int = 1
    const val PAYLOAD_ENTRY_CLASS: String = "com.veryinterestingcam.app.PayloadEntryPointImpl"
}

data class HostBuildInfo(
    val isDebug: Boolean,
    val isPlayFlavor: Boolean,
    val packageName: String,
    val shellAbiVersion: Int,
    val shellVersionCode: Long,
    val shellVersionName: String,
    val shellBranch: String,
    val shellCommitSha: String,
    val shellBuildTimeUtc: String
)

data class ActivePayloadInfo(
    val payloadId: String,
    val versionName: String,
    val buildNumber: Long,
    val branch: String,
    val commitSha: String,
    val builtAtUtc: String,
    val isBuiltIn: Boolean,
    val pendingReleaseVersion: String? = null,
    val pendingReleaseCommit: String? = null,
    val rollbackNotice: String? = null,
    val shellUpgradeRequiredAbi: Int? = null
)

interface HotSwapController {
    val hostInfo: HostBuildInfo
    val activePayloadInfo: StateFlow<ActivePayloadInfo>

    fun checkAndStageReleaseHotUpdate(onResult: (updatedOrStaged: Boolean, message: String) -> Unit)
    fun applyPendingReleaseNow(): Boolean
    fun hotSwapToDebugBranch(
        branch: String,
        manifestJson: String,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    )
    fun resetToBuiltInPayload()
    fun clearRollbackNotice()
    fun triggerSilentShellUpdate(
        apkUrl: String,
        sha256: String,
        sizeBytes: Long,
        versionName: String,
        versionCode: Long,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    )
    fun canInstallPackages(): Boolean
    fun openUnknownSourcesSettings()
}

/**
 * Entry point implemented by `:payload` (`com.veryinterestingcam.app.PayloadEntryPointImpl`)
 * and instantiated either directly (`play` flavor) or via `InMemoryDexClassLoader` (`sideload` flavor).
 */
interface ViCamPayloadEntryPoint {
    fun onAttach(activity: ComponentActivity, controller: HotSwapController)

    @Composable
    fun Content()

    fun onResume()
    fun onPause()
    fun onDestroy()
}
