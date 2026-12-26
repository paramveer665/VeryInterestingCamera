package com.veryinterestingcam.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.veryinterestingcam.app.audio.TactileFeedbackEngine
import com.veryinterestingcam.app.camera.CameraController
import com.veryinterestingcam.app.gl.CameraGlRenderer
import com.veryinterestingcam.app.ui.AppScreen
import com.veryinterestingcam.app.ui.CameraViewModel
import com.veryinterestingcam.app.ui.screens.CameraScreen
import com.veryinterestingcam.app.ui.screens.DebugVersionScreen
import com.veryinterestingcam.app.ui.screens.FilmRollScreen
import com.veryinterestingcam.app.ui.screens.PresetLabScreen
import com.veryinterestingcam.app.ui.screens.TasteMatcherScreen
import com.veryinterestingcam.app.ui.theme.VeryInterestingCameraTheme
import com.veryinterestingcam.app.ui.theme.ViColors
import com.veryinterestingcam.app.update.PromoteAction
import com.veryinterestingcam.host.HotSwapController
import com.veryinterestingcam.host.ViCamPayloadEntryPoint
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Hot-swappable payload entry point loaded by the permanent Shell APK (`:app`).
 * Owns its own [ViewModelStore], [CameraController], [CameraGlRenderer], and [TactileFeedbackEngine]
 * so live `.dex` swaps cleanly tear down hardware/GL resources and re-mount without leaking.
 */
class PayloadEntryPointImpl : ViCamPayloadEntryPoint {

    private lateinit var activity: ComponentActivity
    private lateinit var hostController: HotSwapController
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: CameraViewModel
    private lateinit var feedbackEngine: TactileFeedbackEngine
    private lateinit var glRenderer: CameraGlRenderer
    private lateinit var cameraController: CameraController
    private var glView: GLSurfaceView? = null
    private var attached = false

    override fun onAttach(activity: ComponentActivity, controller: HotSwapController) {
        this.activity = activity
        this.hostController = controller
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        viewModelStore = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CameraViewModel(activity.application) as T
            }
        }
        viewModel = ViewModelProvider(viewModelStore, factory)[CameraViewModel::class.java]
        viewModel.attachHostController(controller)

        feedbackEngine = TactileFeedbackEngine(activity)

        glRenderer = CameraGlRenderer(
            onSurfaceTextureReady = { st ->
                activity.runOnUiThread {
                    if (attached) {
                        cameraController.onSurfaceTextureAvailable(activity, st)
                    }
                }
            },
            onFrameAvailableCallback = {
                glView?.requestRender()
            }
        )

        cameraController = CameraController(
            context = activity,
            glRenderer = glRenderer,
            onCapabilitiesChanged = { minZ, maxZ, hasFlash, supportsHardwareEv, supportsRawDng ->
                viewModel.updateCameraCapabilities(minZ, maxZ, hasFlash, supportsHardwareEv, supportsRawDng)
            },
            onLightTelemetry = { telemetry ->
                viewModel.updateLightTelemetry(telemetry)
            },
            onError = { msg -> viewModel.showStatus(msg) }
        )

        attached = true
    }

    @Composable
    override fun Content() {
        VeryInterestingCameraTheme {
            val state by viewModel.uiState.collectAsState()
            val context = LocalContext.current

            var hasCameraPermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                )
            }
            val permLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasCameraPermission = granted
                if (granted && attached) cameraController.rebindIfReady(activity)
            }

            LaunchedEffect(Unit) {
                if (!hasCameraPermission) {
                    permLauncher.launch(Manifest.permission.CAMERA)
                }
            }

            LaunchedEffect(state.soundEnabled) {
                feedbackEngine.soundEnabled = state.soundEnabled
            }

            LaunchedEffect(state.liveFeatureFlags.hapticsEnabled) {
                feedbackEngine.hapticsEnabled = state.liveFeatureFlags.hapticsEnabled
            }

            LaunchedEffect(state.liveGradeFunctionsGlslOverride) {
                glRenderer.updateGradeFunctionsOverride(state.liveGradeFunctionsGlslOverride)
                glView?.requestRender()
            }

            LaunchedEffect(state.evBias, state.highlightProtectEnabled, state.liveTuning.highlightProtectBiasEv) {
                val opticalEv = state.evBias - if (state.highlightProtectEnabled) state.liveTuning.highlightProtectBiasEv else 0f
                cameraController.setExposureEv(opticalEv)
            }

            LaunchedEffect(state.aeAwbLocked) {
                cameraController.setAeAwbLock(state.aeAwbLocked)
            }

            LaunchedEffect(state.preProcessingMode) {
                cameraController.setPreProcessingMode(state.preProcessingMode)
            }

            LaunchedEffect(state.histogramEnabled) {
                cameraController.histogramEnabled = state.histogramEnabled
            }

            LaunchedEffect(state.zoomRatio) {
                cameraController.setZoomRatio(state.zoomRatio)
            }

            LaunchedEffect(state.flashMode) {
                cameraController.setFlashMode(state.flashMode)
            }

            // Auto-dismiss hardware status toast
            LaunchedEffect(state.statusMessage) {
                if (state.statusMessage != null) {
                    delay(2600L)
                    viewModel.clearStatusMessage()
                    if (state.hotRollbackNotice != null) {
                        viewModel.clearHotRollbackNotice()
                    }
                }
            }

            BackHandler(enabled = state.showUpdateDialog || state.currentScreen != AppScreen.CAMERA) {
                feedbackEngine.playToggleClack()
                if (state.showUpdateDialog) {
                    if (!state.isDownloadingUpdate) {
                        viewModel.dismissUpdateDialog()
                    }
                } else {
                    viewModel.navigateBack()
                }
            }

            Box(modifier = Modifier.fillMaxSize().background(ViColors.ChassisGraphite)) {
                if (!hasCameraPermission) {
                    PermissionHardwareCard(
                        onGrantClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenTasteMatch = { viewModel.navigate(AppScreen.TASTE_MATCH) }
                    )
                }

                when (state.currentScreen) {
                    AppScreen.CAMERA -> {
                        if (hasCameraPermission) {
                            CameraScreen(
                                state = state,
                                glRenderer = glRenderer,
                                onCreateGlView = {
                                    GLSurfaceView(context).apply {
                                        setEGLContextClientVersion(3)
                                        preserveEGLContextOnPause = true
                                        setRenderer(glRenderer)
                                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                                        glView = this
                                    }
                                },
                                onFocusTap = { nx, ny ->
                                    feedbackEngine.playDialTick()
                                    cameraController.focusAtPoint(nx, ny)
                                },
                                onZoomChange = { z -> viewModel.setZoomRatio(z) },
                                onCycleFlash = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.cycleFlashMode()
                                },
                                onCycleGrid = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.cycleGridMode()
                                },
                                onCycleTimer = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.cycleTimer()
                                },
                                onCycleAspect = {
                                    feedbackEngine.playPresetSnap()
                                    viewModel.cycleAspectRatio()
                                },
                                onToggleSplit = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleSplitCompare()
                                },
                                onSplitPositionChange = { pos -> viewModel.setSplitPosition(pos) },
                                onToggleSound = {
                                    viewModel.toggleSound()
                                    feedbackEngine.playToggleClack()
                                },
                                onToggleHighlightProtect = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleHighlightProtect()
                                },
                                onToggleAeAwbLock = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleAeAwbLock()
                                },
                                onCyclePreProcessing = {
                                    feedbackEngine.playPresetSnap()
                                    viewModel.cyclePreProcessingMode()
                                },
                                onToggleRawDng = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleRawDng()
                                },
                                onToggleCleanMaster = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleCleanMaster()
                                },
                                onToggleHistogram = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleHistogram()
                                },
                                onToggleZebra = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.toggleZebra()
                                },
                                onSwitchCamera = {
                                    feedbackEngine.playToggleClack()
                                    cameraController.switchCamera()
                                    viewModel.setFrontCameraFlag(cameraController.isFrontCamera)
                                },
                                onSelectDialMode = { mode ->
                                    feedbackEngine.playToggleClack()
                                    viewModel.setDialMode(mode)
                                },
                                onDialStep = { delta ->
                                    if (state.dialMode.name == "PRESET") {
                                        feedbackEngine.playPresetSnap()
                                    } else {
                                        feedbackEngine.playDialTick()
                                    }
                                    viewModel.handleDialStep(delta)
                                },
                                onShutterClick = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.triggerShutterWithTimer {
                                        feedbackEngine.playShutterClick()
                                        if (state.rawDngEnabled && state.supportsRawDng) {
                                            cameraController.captureRawAndJpeg(
                                                onCaptured = { bytes, dngBytes, rot, mirror ->
                                                    viewModel.processAndSaveCapture(bytes, rot, mirror, dngBytes)
                                                },
                                                onCaptureError = { err ->
                                                    viewModel.showStatus("Capture failed: ${err.message}")
                                                }
                                            )
                                        } else {
                                            cameraController.captureStillJpeg(
                                                onCaptured = { bytes, rot, mirror ->
                                                    viewModel.processAndSaveCapture(bytes, rot, mirror)
                                                },
                                                onCaptureError = { err ->
                                                    viewModel.showStatus("Capture failed: ${err.message}")
                                                }
                                            )
                                        }
                                    }
                                },
                                onOpenTasteMatch = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.navigate(AppScreen.TASTE_MATCH)
                                },
                                onOpenPresetLab = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.navigate(AppScreen.PRESET_LAB)
                                },
                                onOpenFilmRoll = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.navigate(AppScreen.FILM_ROLL)
                                },
                                onOpenOtaUpdate = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.openUpdateDialog()
                                },
                                onOpenDebugVersions = {
                                    if (state.isDebugBuild) {
                                        feedbackEngine.playToggleClack()
                                        viewModel.navigate(AppScreen.DEBUG_VERSIONS)
                                    }
                                }
                            )
                        }
                    }

                    AppScreen.TASTE_MATCH -> {
                        TasteMatcherScreen(
                            state = state,
                            onBack = {
                                feedbackEngine.playToggleClack()
                                viewModel.navigateBack()
                            },
                            onModeChange = {
                                feedbackEngine.playToggleClack()
                                viewModel.setTasteMode(it)
                            },
                            onTastePhotosPicked = viewModel::onTastePhotosPicked,
                            onClearTastePhotos = viewModel::clearTastePhotos,
                            onTasteNameChange = viewModel::setTastePresetName,
                            onAnalyzeTaste = {
                                feedbackEngine.playPresetSnap()
                                viewModel.analyzeTasteProfile()
                            },
                            onSaveTastePreset = {
                                feedbackEngine.playPresetSnap()
                                viewModel.saveAndActivateTastePreset()
                            },
                            onBeforePicked = viewModel::onBeforePhotoPicked,
                            onAfterPicked = viewModel::onAfterPhotoPicked,
                            onLutNameChange = viewModel::setLutPresetName,
                            onCalibrateLut = {
                                feedbackEngine.playPresetSnap()
                                viewModel.calibrateBeforeAfterLut()
                            },
                            onSaveLutPreset = {
                                feedbackEngine.playPresetSnap()
                                viewModel.saveAndActivateCalibratedLut()
                            }
                        )
                    }

                    AppScreen.PRESET_LAB -> {
                        PresetLabScreen(
                            state = state,
                            onBack = {
                                feedbackEngine.playToggleClack()
                                viewModel.navigateBack()
                            },
                            onSelectPreset = {
                                feedbackEngine.playPresetSnap()
                                viewModel.selectLabPreset(it)
                            },
                            onUpdateGrade = viewModel::updateLabGrade,
                            onUpdateAspect = viewModel::updateLabAspect,
                            onUpdateFrame = viewModel::updateLabFrame,
                            onUpdateDateStamp = viewModel::updateLabDateStamp,
                            onUpdateDefaultEv = viewModel::updateLabDefaultEv,
                            onUpdateName = viewModel::updateLabName,
                            onDuplicate = {
                                feedbackEngine.playPresetSnap()
                                viewModel.duplicateCurrentLabPreset()
                            },
                            onDelete = {
                                feedbackEngine.playToggleClack()
                                viewModel.deleteCurrentLabPreset()
                            },
                            onSaveAndApply = {
                                feedbackEngine.playPresetSnap()
                                viewModel.applyAndSaveLabPreset()
                            },
                            onPickTestPhoto = viewModel::onLabTestPhotoPicked,
                            onExportCube = {
                                val (fileName, cubeText) = viewModel.exportLabPresetCubeString()
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TITLE, fileName)
                                    putExtra(Intent.EXTRA_SUBJECT, fileName)
                                    putExtra(Intent.EXTRA_TEXT, cubeText)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Export $fileName"))
                            },
                            onImportCube = { cubeText, fileName ->
                                viewModel.importCubeFromText(cubeText, fileName)
                            },
                            onTick = { feedbackEngine.playDialTick() }
                        )
                    }

                    AppScreen.FILM_ROLL -> {
                        FilmRollScreen(
                            shots = state.recentShots,
                            onBack = {
                                feedbackEngine.playToggleClack()
                                viewModel.navigateBack()
                            },
                            onDelete = viewModel::deleteShot
                        )
                    }

                    AppScreen.DEBUG_VERSIONS -> {
                        if (state.isDebugBuild) {
                            DebugVersionScreen(
                                state = state,
                                packageName = activity.packageName,
                                onBack = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.navigateBack()
                                },
                                onRefresh = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.refreshDebugBranches()
                                },
                                onInstallBranch = { branchBuild ->
                                    feedbackEngine.playToggleClack()
                                    viewModel.hotSwapToDebugBranch(branchBuild)
                                },
                                onApproveBranch = { branchBuild ->
                                    feedbackEngine.playPresetSnap()
                                    viewModel.promoteOrRejectQueueHead(branchBuild, PromoteAction.APPROVE)
                                },
                                onRejectBranch = { branchBuild ->
                                    feedbackEngine.playToggleClack()
                                    viewModel.promoteOrRejectQueueHead(branchBuild, PromoteAction.REJECT)
                                },
                                onSavePromoteToken = { token ->
                                    feedbackEngine.playToggleClack()
                                    viewModel.savePromoteToken(token)
                                },
                                onClearPromoteToken = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.clearPromoteToken()
                                },
                                onResetToBuiltIn = {
                                    feedbackEngine.playToggleClack()
                                    viewModel.resetToBuiltInPayload()
                                }
                            )
                        }
                    }
                }

                // Transient hardware LED status pill
                AnimatedVisibility(
                    visible = state.statusMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 62.dp, start = 18.dp, end = 18.dp)
                ) {
                    state.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = ViColors.CeramicWhite,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ViColors.InsetWell.copy(alpha = 0.94f))
                                .border(1.dp, ViColors.SignalOrange, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                if (state.showUpdateDialog) {
                    val manifest = state.availableUpdate
                    val hasPendingHot = !state.pendingHotReleaseVersion.isNullOrBlank()
                    val shellAbiNeedsUpgrade = (state.shellUpgradeRequiredAbi ?: 0) > state.shellAbiVersion
                    AlertDialog(
                        onDismissRequest = { if (!state.isDownloadingUpdate) viewModel.dismissUpdateDialog() },
                        containerColor = ViColors.DeckAnodized,
                        title = {
                            Text(
                                text = when {
                                    shellAbiNeedsUpgrade -> "SHELL ABI UPDATE"
                                    hasPendingHot -> "HOT-SWAP READY"
                                    else -> "PURE OTA & LIVE SYNC"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                color = ViColors.CeramicWhite
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (state.liveConfigVersion > 0) {
                                        "LIVE SYNC: v${state.liveConfigVersion} (ACTIVE)"
                                    } else {
                                        "LIVE SYNC: BUILT-IN (SYNCING...)"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = ViColors.ReadySage
                                )
                                val payloadSource = when {
                                    state.isPlayFlavor -> "PLAY BUNDLE"
                                    state.activePayloadIsBuiltIn -> "BUILT-IN .DEX"
                                    else -> "IN-APP OTA .DEX"
                                }
                                Text(
                                    text = "PAYLOAD: v${state.installedVersionName} · ${state.installedCommitSha} ($payloadSource)",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = ViColors.CeramicWhite
                                )
                                Text(
                                    text = "SHELL ABI: v${state.shellAbiVersion} · ${state.installedBranch}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = ViColors.AluminumMuted
                                )
                                if (hasPendingHot) {
                                    Text(
                                        text = "STAGED: v${state.pendingHotReleaseVersion} (${state.pendingHotReleaseCommit.orEmpty()}) — applies automatically on next resume or tap APPLY NOW.",
                                        fontSize = 11.sp,
                                        color = ViColors.ReadySage
                                    )
                                } else if (shellAbiNeedsUpgrade && manifest != null) {
                                    val sizeMb = manifest.sizeBytes / 1048576.0
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "RARE SHELL UPDATE: v%s · BUILD %d (%.2f MB)",
                                            manifest.versionName,
                                            manifest.versionCode,
                                            sizeMb
                                        ),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp,
                                        color = ViColors.AmberLed
                                    )
                                    Text(
                                        text = "This update bumps the Shell ABI. On Android 12+ it installs silently via PackageInstaller with zero manual confirmation.",
                                        fontSize = 11.sp,
                                        color = ViColors.AluminumMuted
                                    )
                                } else {
                                    Text(
                                        text = "Presets, tuning, GLSL shaders, and full app code hot-swap cleanly over the air inside the app with zero manual APK installs.",
                                        fontSize = 11.sp,
                                        color = ViColors.AluminumMuted
                                    )
                                }
                                if (state.isDownloadingUpdate) {
                                    LinearProgressIndicator(
                                        progress = { state.updateDownloadProgress.coerceIn(0f, 1f) },
                                        color = ViColors.SignalOrange,
                                        trackColor = ViColors.InsetWell,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                state.updateStatusNote?.let { note ->
                                    Text(
                                        text = note,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = if (note.startsWith("Update failed") || note.startsWith("Unable")) {
                                            ViColors.DangerRed
                                        } else {
                                            ViColors.AluminumMuted
                                        }
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            when {
                                hasPendingHot -> {
                                    TextButton(onClick = { viewModel.applyPendingHotRelease() }) {
                                        Text(
                                            text = "APPLY NOW",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 10.5.sp,
                                            color = ViColors.ReadySage
                                        )
                                    }
                                }
                                !state.isPlayFlavor && shellAbiNeedsUpgrade && manifest != null -> {
                                    TextButton(
                                        enabled = !state.isDownloadingUpdate,
                                        onClick = { viewModel.triggerSilentShellUpdate() }
                                    ) {
                                        Text(
                                            text = "UPDATE SHELL (SILENT)",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 10.5.sp,
                                            color = ViColors.SignalOrange
                                        )
                                    }
                                }
                                else -> {
                                    TextButton(
                                        enabled = !state.isCheckingUpdate,
                                        onClick = {
                                            viewModel.checkForHotReleaseUpdate(silent = false)
                                            viewModel.checkForOtaUpdate(silent = false)
                                        }
                                    ) {
                                        Text(
                                            text = if (state.isCheckingUpdate) "CHECKING..." else "CHECK OTA",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            color = ViColors.AmberLed
                                        )
                                    }
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !state.isDownloadingUpdate,
                                onClick = { viewModel.dismissUpdateDialog() }
                            ) {
                                Text(
                                    text = "CLOSE",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = ViColors.CeramicWhite
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        glView?.onResume()
    }

    override fun onPause() {
        glView?.onPause()
    }

    override fun onDestroy() {
        attached = false
        glView?.onPause()
        glView = null
        cameraController.shutdown()
        feedbackEngine.release()
        viewModelStore.clear()
    }
}

@Composable
private fun PermissionHardwareCard(
    onGrantClick: () -> Unit,
    onOpenTasteMatch: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ViColors.DeckAnodized)
                .border(1.2.dp, ViColors.BevelHighlight, RoundedCornerShape(18.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(ViColors.InsetWell)
                    .border(2.dp, ViColors.SignalOrange, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(ViColors.SignalOrange)
                )
            }
            Text(
                text = "VI·CAM",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 22.sp,
                letterSpacing = 2.sp,
                color = ViColors.CeramicWhite
            )
            Text(
                text = "Grant camera access to launch the live OpenGL ES 3.0 viewfinder and burn your editing taste directly into every shot.",
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                color = ViColors.AluminumMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(containerColor = ViColors.SignalOrange),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text("ENABLE CAMERA", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
            Button(
                onClick = onOpenTasteMatch,
                colors = ButtonDefaults.buttonColors(containerColor = ViColors.MachinedCap),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Text("TRY TASTE MATCHER FIRST", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = ViColors.CeramicWhite)
            }
        }
    }
}
