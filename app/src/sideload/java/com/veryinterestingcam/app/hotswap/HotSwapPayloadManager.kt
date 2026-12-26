package com.veryinterestingcam.app.hotswap

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import com.veryinterestingcam.app.BuildConfig
import com.veryinterestingcam.app.ShellHostBridge
import com.veryinterestingcam.host.ActivePayloadInfo
import com.veryinterestingcam.host.HostAbi
import com.veryinterestingcam.host.HostBuildInfo
import com.veryinterestingcam.host.HotSwapController
import com.veryinterestingcam.host.ViCamPayloadEntryPoint
import dalvik.system.InMemoryDexClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sideload runtime Hot-Swap Engine implementing both [ShellHostBridge] and [HotSwapController].
 *
 * - Loads verified `.dex` bundles entirely in memory via [InMemoryDexClassLoader] (zero TOCTOU,
 *   full Android 14+ W^X compliance).
 * - Automatically quarantines crashing bundles and rolls back to previous-known-good or built-in.
 * - Release: stages updates silently in background and swaps on next launch/resume (or APPLY NOW).
 * - Debug: auto-updates newer commits on the tracked branch AND supports 1-tap live switching
 *   to any branch/commit (including rollbacks).
 */
class HotSwapPayloadManager(
    private val application: Application,
    private val activity: ComponentActivity
) : ShellHostBridge, HotSwapController {

    override val hostInfo: HostBuildInfo = buildHostInfo(application)

    private val slotStore = HotSwapSlotStore(application.noBackupFilesDir)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkInFlight = AtomicBoolean(false)
    private var lastAutoCheckMs = 0L
    private var isResumed = false
    private var currentBootPayloadId: String? = null

    private val _payloadGeneration = MutableStateFlow(0)
    override val payloadGeneration: StateFlow<Int> = _payloadGeneration.asStateFlow()

    private val _activePayloadInfo = MutableStateFlow(builtInPayloadInfo())
    override val activePayloadInfo: StateFlow<ActivePayloadInfo> = _activePayloadInfo.asStateFlow()

    private val _activeEntryPoint: MutableStateFlow<ViCamPayloadEntryPoint>
    override val activeEntryPoint: StateFlow<ViCamPayloadEntryPoint>

    init {
        val bootPlan = slotStore.prepareBoot()
        val initial = loadInitialEntryPoint(bootPlan.payloadIdToBoot, bootPlan.rollbackNotice)
        currentBootPayloadId = initial.second
        _activePayloadInfo.value = initial.third
        _activeEntryPoint = MutableStateFlow(initial.first)
        activeEntryPoint = _activeEntryPoint.asStateFlow()
        refreshStagedNotice()
    }

    override fun onHostResume() {
        isResumed = true
        if (!hostInfo.isDebug) {
            // Silently activate a previously staged Release hot bundle on resume
            if (slotStore.readState().stagedPayloadId != null) {
                applyPendingReleaseNow()
                return
            }
            val now = System.currentTimeMillis()
            if (now - lastAutoCheckMs >= RELEASE_CHECK_INTERVAL_MS) {
                lastAutoCheckMs = now
                checkAndStageReleaseHotUpdate { _, _ -> }
            }
        } else {
            val now = System.currentTimeMillis()
            if (now - lastAutoCheckMs >= DEBUG_CHECK_INTERVAL_MS) {
                lastAutoCheckMs = now
                autoCheckDebugTrackedBranch()
            }
        }
    }

    override fun onHostPause() {
        isResumed = false
    }

    override fun onHostDestroy() {
        isResumed = false
        scope.cancel()
    }

    override fun markCurrentBootHealthy() {
        slotStore.markBootHealthy(currentBootPayloadId)
    }

    override fun handleUncaughtException(throwable: Throwable) {
        val activeId = currentBootPayloadId
        if (!activeId.isNullOrBlank()) {
            slotStore.quarantineAndRollback(
                failedId = activeId,
                reason = "Rolled back after crash in $activeId: ${throwable.javaClass.simpleName}"
            )
        }
    }

    override fun clearRollbackNotice() {
        slotStore.clearRollbackNotice()
        _activePayloadInfo.update { it.copy(rollbackNotice = null) }
    }

    override fun canInstallPackages(): Boolean = SilentPackageInstaller.canInstallPackages(application)

    override fun openUnknownSourcesSettings() = SilentPackageInstaller.openUnknownSourcesSettings(application)

    override fun checkAndStageReleaseHotUpdate(onResult: (updatedOrStaged: Boolean, message: String) -> Unit) {
        if (!checkInFlight.compareAndSet(false, true)) {
            postMain { onResult(false, "Update check already running") }
            return
        }
        scope.launch {
            try {
                val rawJson = HotBundleDownloader.fetchReleaseManifestJson()
                    ?: run {
                        postMain { onResult(false, "No hot-swap release manifest available yet") }
                        return@launch
                    }
                val manifest = HotBundleManifestParser.parse(rawJson)
                if (manifest.minShellAbiVersion > hostInfo.shellAbiVersion) {
                    _activePayloadInfo.update { it.copy(shellUpgradeRequiredAbi = manifest.minShellAbiVersion) }
                    postMain { onResult(true, "Shell ABI v${manifest.minShellAbiVersion} update required") }
                    return@launch
                }
                val cur = _activePayloadInfo.value
                val state = slotStore.readState()
                val targetId = manifest.payloadId()
                if (targetId in state.quarantinedPayloadIds) {
                    postMain { onResult(false, "Skipped quarantined bundle ${manifest.commitSha}") }
                    return@launch
                }
                if (cur.commitSha == manifest.commitSha && cur.branch == manifest.branch && !cur.isBuiltIn) {
                    postMain { onResult(false, "Hot-swap payload is up to date (${manifest.commitSha})") }
                    return@launch
                }
                if (state.stagedPayloadId == targetId) {
                    refreshStagedNotice()
                    postMain { onResult(true, "v${manifest.versionName} (${manifest.commitSha}) staged — tap APPLY NOW") }
                    return@launch
                }
                if (cur.isBuiltIn && cur.commitSha == manifest.commitSha && cur.branch == manifest.branch) {
                    postMain { onResult(false, "Already running latest built-in payload (${manifest.commitSha})") }
                    return@launch
                }

                val dexBytes = HotBundleDownloader.downloadDexBytes(manifest)
                if (!HotBundleCrypto.verifyManifestAndDex(manifest, dexBytes)) {
                    throw SecurityException("Hot-swap bundle failed ECDSA P-256 or SHA-256 verification")
                }
                slotStore.stageBundle(manifest, dexBytes, rawJson)
                refreshStagedNotice()
                postMain {
                    onResult(
                        true,
                        "Staged v${manifest.versionName} (${manifest.commitSha}) — applies on resume or APPLY NOW"
                    )
                }
            } catch (t: Throwable) {
                postMain { onResult(false, "Hot-swap check failed: ${t.message ?: "error"}") }
            } finally {
                checkInFlight.set(false)
            }
        }
    }

    override fun applyPendingReleaseNow(): Boolean {
        val promotedId = slotStore.promoteStagedNow() ?: return false
        val stored = slotStore.loadBundle(promotedId) ?: run {
            slotStore.quarantineAndRollback(promotedId, "Missing staged bundle files for $promotedId")
            return false
        }
        return swapToVerifiedBundle(stored, trackBranch = null)
    }

    override fun hotSwapToDebugBranch(
        branch: String,
        manifestJson: String,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        scope.launch {
            try {
                val manifest = HotBundleManifestParser.parse(manifestJson)
                if (manifest.minShellAbiVersion > hostInfo.shellAbiVersion) {
                    _activePayloadInfo.update { it.copy(shellUpgradeRequiredAbi = manifest.minShellAbiVersion) }
                    postMain {
                        onResult(false, "Branch requires Shell ABI v${manifest.minShellAbiVersion} (current: v${hostInfo.shellAbiVersion})")
                    }
                    return@launch
                }
                val dexBytes = HotBundleDownloader.downloadDexBytes(manifest) { p ->
                    postMain { onProgress(p) }
                }
                if (!HotBundleCrypto.verifyManifestAndDex(manifest, dexBytes)) {
                    throw SecurityException("ECDSA P-256 signature or SHA-256 mismatch for $branch")
                }
                val id = slotStore.activateBundleImmediately(
                    manifest = manifest,
                    dexBytes = dexBytes,
                    rawManifestJson = manifestJson,
                    trackDebugBranch = branch
                )
                val stored = StoredBundle(id, manifest, manifestJson, dexBytes)
                postMain {
                    val ok = swapToVerifiedBundle(stored, trackBranch = branch)
                    if (ok) {
                        onResult(true, "Hot-swapped live to $branch (${manifest.commitSha})")
                    } else {
                        onResult(false, "Bundle failed to start — rolled back safely")
                    }
                }
            } catch (t: Throwable) {
                postMain {
                    onResult(false, "Hot-swap failed: ${t.message ?: "error"}")
                }
            }
        }
    }

    override fun resetToBuiltInPayload() {
        slotStore.resetToBuiltIn()
        postMain {
            try {
                val builtIn = instantiateBuiltInEntryPoint()
                swapEntryPoint(builtIn, payloadId = null, info = builtInPayloadInfo())
            } catch (_: Throwable) {
                // Keep existing entry point if built-in failed unexpectedly
            }
        }
    }

    override fun triggerSilentShellUpdate(
        apkUrl: String,
        sha256: String,
        sizeBytes: Long,
        versionName: String,
        versionCode: Long,
        onProgress: (Float) -> Unit,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        scope.launch {
            try {
                val otaDir = File(application.cacheDir, "shell_ota")
                val apkFile = HotBundleDownloader.downloadAndVerifyShellApk(
                    apkUrl = apkUrl,
                    expectedSha256 = sha256,
                    expectedSizeBytes = sizeBytes,
                    versionName = versionName,
                    versionCode = versionCode,
                    targetDir = otaDir,
                    onProgress = { p -> postMain { onProgress(p) } }
                )
                val commitResult = SilentPackageInstaller.commitSilentSelfUpdate(application, apkFile)
                commitResult.fold(
                    onSuccess = {
                        val msg = if (SilentPackageInstaller.isSilentSelfUpdateSupported()) {
                            "Silent Shell v$versionName update committed — app will refresh automatically"
                        } else {
                            "Shell v$versionName ready — confirm update prompt on Android 8–11"
                        }
                        postMain { onResult(true, msg) }
                    },
                    onFailure = { err ->
                        postMain { onResult(false, "Shell update failed: ${err.message ?: "installer error"}") }
                    }
                )
            } catch (t: Throwable) {
                postMain { onResult(false, "Shell update failed: ${t.message ?: "download error"}") }
            }
        }
    }

    private fun autoCheckDebugTrackedBranch() {
        if (!checkInFlight.compareAndSet(false, true)) return
        val trackedBranch = slotStore.getDebugTrackedBranch() ?: hostInfo.shellBranch
        if (trackedBranch.isBlank() || trackedBranch == "local") {
            checkInFlight.set(false)
            return
        }
        scope.launch {
            try {
                val rawJson = HotBundleDownloader.fetchDebugBranchManifestJson(trackedBranch) ?: return@launch
                val manifest = HotBundleManifestParser.parse(rawJson)
                if (manifest.minShellAbiVersion > hostInfo.shellAbiVersion) {
                    _activePayloadInfo.update { it.copy(shellUpgradeRequiredAbi = manifest.minShellAbiVersion) }
                    return@launch
                }
                val cur = _activePayloadInfo.value
                val state = slotStore.readState()
                val targetId = manifest.payloadId()
                if (targetId in state.quarantinedPayloadIds) return@launch
                if (cur.branch == manifest.branch && cur.commitSha == manifest.commitSha) return@launch

                val dexBytes = HotBundleDownloader.downloadDexBytes(manifest)
                if (!HotBundleCrypto.verifyManifestAndDex(manifest, dexBytes)) return@launch

                val id = slotStore.activateBundleImmediately(manifest, dexBytes, rawJson, trackDebugBranch = trackedBranch)
                val stored = StoredBundle(id, manifest, rawJson, dexBytes)
                postMain {
                    swapToVerifiedBundle(stored, trackBranch = trackedBranch)
                }
            } catch (_: Throwable) {
                // Silent auto-check on debug branch never interrupts testing
            } finally {
                checkInFlight.set(false)
            }
        }
    }

    private fun swapToVerifiedBundle(stored: StoredBundle, trackBranch: String?): Boolean {
        if (!HotBundleCrypto.verifyManifestAndDex(stored.manifest, stored.dexBytes)) {
            val fallbackId = slotStore.quarantineAndRollback(
                stored.payloadId,
                "Blocked unverified hot-swap bundle (${stored.manifest.commitSha})"
            )
            rollbackToFallback(fallbackId)
            return false
        }
        return try {
            val nextEntry = instantiateFromDexBytes(stored.dexBytes)
            val info = ActivePayloadInfo(
                payloadId = stored.payloadId,
                versionName = stored.manifest.versionName,
                buildNumber = stored.manifest.buildNumber,
                branch = stored.manifest.branch,
                commitSha = stored.manifest.commitSha,
                builtAtUtc = stored.manifest.builtAtUtc,
                isBuiltIn = false,
                pendingReleaseVersion = null,
                pendingReleaseCommit = null,
                rollbackNotice = null,
                shellUpgradeRequiredAbi = null
            )
            if (trackBranch != null) {
                slotStore.setDebugTrackedBranch(trackBranch)
            }
            swapEntryPoint(nextEntry, payloadId = stored.payloadId, info = info)
            true
        } catch (t: Throwable) {
            val fallbackId = slotStore.quarantineAndRollback(
                stored.payloadId,
                "Rolled back from ${stored.manifest.branch} (${stored.manifest.commitSha}): ${t.javaClass.simpleName}"
            )
            rollbackToFallback(fallbackId)
            false
        }
    }

    private fun rollbackToFallback(fallbackId: String?) {
        val loaded = loadInitialEntryPoint(fallbackId, slotStore.readState().lastRollbackNotice)
        swapEntryPoint(loaded.first, payloadId = loaded.second, info = loaded.third)
    }

    private fun swapEntryPoint(
        newEntry: ViCamPayloadEntryPoint,
        payloadId: String?,
        info: ActivePayloadInfo
    ) {
        val old = _activeEntryPoint.value
        try {
            if (isResumed) old.onPause()
            old.onDestroy()
        } catch (_: Throwable) {
            // Best-effort old payload cleanup
        }
        currentBootPayloadId = payloadId
        _activePayloadInfo.value = info
        newEntry.onAttach(activity, this)
        _activeEntryPoint.value = newEntry
        _payloadGeneration.update { it + 1 }
        if (isResumed) {
            newEntry.onResume()
        }
    }

    private fun loadInitialEntryPoint(
        candidateId: String?,
        initialNotice: String?
    ): Triple<ViCamPayloadEntryPoint, String?, ActivePayloadInfo> {
        var notice = initialNotice
        if (!candidateId.isNullOrBlank()) {
            val stored = slotStore.loadBundle(candidateId)
            if (stored != null &&
                stored.manifest.minShellAbiVersion <= hostInfo.shellAbiVersion &&
                HotBundleCrypto.verifyManifestAndDex(stored.manifest, stored.dexBytes)
            ) {
                try {
                    val entry = instantiateFromDexBytes(stored.dexBytes)
                    entry.onAttach(activity, this)
                    val info = ActivePayloadInfo(
                        payloadId = stored.payloadId,
                        versionName = stored.manifest.versionName,
                        buildNumber = stored.manifest.buildNumber,
                        branch = stored.manifest.branch,
                        commitSha = stored.manifest.commitSha,
                        builtAtUtc = stored.manifest.builtAtUtc,
                        isBuiltIn = false,
                        rollbackNotice = notice
                    )
                    return Triple(entry, stored.payloadId, info)
                } catch (t: Throwable) {
                    val fallbackId = slotStore.quarantineAndRollback(
                        stored.payloadId,
                        "Rolled back from ${stored.manifest.commitSha}: ${t.javaClass.simpleName}"
                    )
                    notice = slotStore.readState().lastRollbackNotice
                    if (fallbackId != null && fallbackId != candidateId) {
                        val fb = slotStore.loadBundle(fallbackId)
                        if (fb != null && HotBundleCrypto.verifyManifestAndDex(fb.manifest, fb.dexBytes)) {
                            try {
                                val entry = instantiateFromDexBytes(fb.dexBytes)
                                entry.onAttach(activity, this)
                                val info = ActivePayloadInfo(
                                    payloadId = fb.payloadId,
                                    versionName = fb.manifest.versionName,
                                    buildNumber = fb.manifest.buildNumber,
                                    branch = fb.manifest.branch,
                                    commitSha = fb.manifest.commitSha,
                                    builtAtUtc = fb.manifest.builtAtUtc,
                                    isBuiltIn = false,
                                    rollbackNotice = notice
                                )
                                return Triple(entry, fb.payloadId, info)
                            } catch (_: Throwable) {
                                // Fall through to built-in payload
                            }
                        }
                    }
                }
            } else {
                slotStore.quarantineAndRollback(candidateId, "Rejected invalid or incompatible hot-swap bundle")
                notice = slotStore.readState().lastRollbackNotice
            }
        }

        val builtIn = instantiateBuiltInEntryPoint()
        builtIn.onAttach(activity, this)
        return Triple(builtIn, null, builtInPayloadInfo(notice))
    }

    private fun instantiateBuiltInEntryPoint(): ViCamPayloadEntryPoint {
        val dexBytes = application.assets.open(BUILTIN_DEX_ASSET).use { it.readBytes() }
        return instantiateFromDexBytes(dexBytes)
    }

    private fun instantiateFromDexBytes(dexBytes: ByteArray): ViCamPayloadEntryPoint {
        val buffer = ByteBuffer.wrap(dexBytes)
        val loader = InMemoryDexClassLoader(buffer, activity.classLoader)
        val clazz = loader.loadClass(HostAbi.PAYLOAD_ENTRY_CLASS)
        val instance = clazz.getDeclaredConstructor().newInstance()
        return instance as ViCamPayloadEntryPoint
    }

    private fun refreshStagedNotice() {
        val staged = slotStore.loadStagedManifest()
        _activePayloadInfo.update {
            it.copy(
                pendingReleaseVersion = staged?.versionName,
                pendingReleaseCommit = staged?.commitSha
            )
        }
    }

    private fun builtInPayloadInfo(rollbackNotice: String? = null): ActivePayloadInfo {
        return ActivePayloadInfo(
            payloadId = "builtin",
            versionName = hostInfo.shellVersionName,
            buildNumber = hostInfo.shellVersionCode,
            branch = hostInfo.shellBranch,
            commitSha = hostInfo.shellCommitSha,
            builtAtUtc = hostInfo.shellBuildTimeUtc,
            isBuiltIn = true,
            rollbackNotice = rollbackNotice
        )
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val BUILTIN_DEX_ASSET = "builtin-payload.dex"
        private const val RELEASE_CHECK_INTERVAL_MS = 60_000L
        private const val DEBUG_CHECK_INTERVAL_MS = 30_000L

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
                isPlayFlavor = BuildConfig.IS_PLAY_FLAVOR,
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
