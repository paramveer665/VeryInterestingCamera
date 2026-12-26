package com.veryinterestingcam.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import com.veryinterestingcam.app.ui.theme.ViColors
import com.veryinterestingcam.app.ui.theme.VeryInterestingCameraTheme
import com.veryinterestingcam.app.update.OtaUpdateInstaller
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()
    private lateinit var feedbackEngine: TactileFeedbackEngine
    private lateinit var glRenderer: CameraGlRenderer
    private lateinit var cameraController: CameraController
    private var glView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        feedbackEngine = TactileFeedbackEngine(this)

        glRenderer = CameraGlRenderer(
            onSurfaceTextureReady = { st ->
                runOnUiThread {
                    cameraController.onSurfaceTextureAvailable(this, st)
                }
            },
            onFrameAvailableCallback = {
                glView?.requestRender()
            }
        )

        cameraController = CameraController(
            context = this,
            glRenderer = glRenderer,
            onCapabilitiesChanged = { minZ, maxZ, hasFlash, supportsHardwareEv, supportsRawDng ->
                viewModel.updateCameraCapabilities(minZ, maxZ, hasFlash, supportsHardwareEv, supportsRawDng)
            },
            onLightTelemetry = { telemetry ->
                viewModel.updateLightTelemetry(telemetry)
            },
            onError = { msg -> viewModel.showStatus(msg) }
        )

        setContent {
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
                    if (granted) cameraController.rebindIfReady(this@MainActivity)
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
                    }
                }

                // Handle Android system back button/gesture so users return to the last screen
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
                                    packageName = packageName,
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
                                        viewModel.downloadAndInstallBranchBuild(branchBuild) { apkFile ->
                                            if (OtaUpdateInstaller.canInstallPackages(this@MainActivity)) {
                                                OtaUpdateInstaller.launchApkInstaller(this@MainActivity, apkFile)
                                            } else {
                                                viewModel.showStatus("Allow 'Install unknown apps' to switch debug branches")
                                                OtaUpdateInstaller.openUnknownSourcesSettings(this@MainActivity)
                                            }
                                        }
                                    },
                                    onApproveBranch = { branchBuild ->
                                        feedbackEngine.playPresetSnap()
                                        viewModel.promoteOrRejectQueueHead(
                                            branchBuild,
                                            com.veryinterestingcam.app.update.PromoteAction.APPROVE
                                        )
                                    },
                                    onRejectBranch = { branchBuild ->
                                        feedbackEngine.playToggleClack()
                                        viewModel.promoteOrRejectQueueHead(
                                            branchBuild,
                                            com.veryinterestingcam.app.update.PromoteAction.REJECT
                                        )
                                    },
                                    onSavePromoteToken = { token ->
                                        feedbackEngine.playToggleClack()
                                        viewModel.savePromoteToken(token)
                                    },
                                    onClearPromoteToken = {
                                        feedbackEngine.playToggleClack()
                                        viewModel.clearPromoteToken()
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
                        val hasVerifiedApk = manifest != null && state.downloadedApkFile?.isFile == true
                        AlertDialog(
                            onDismissRequest = { if (!state.isDownloadingUpdate) viewModel.dismissUpdateDialog() },
                            containerColor = ViColors.DeckAnodized,
                            title = {
                                Text(
                                    text = if (state.majorUpdateRequired) "MAJOR APP UPDATE" else "LIVE SYNC & UPDATES",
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
                                    Text(
                                        text = "INSTALLED: v${state.installedVersionName} · BUILD ${state.installedVersionCode}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = ViColors.AluminumMuted
                                    )
                                    if (manifest != null) {
                                        val sizeMb = manifest.sizeBytes / 1048576.0
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%s: v%s · BUILD %d (%s · %.2f MB)",
                                                if (state.majorUpdateRequired) "MAJOR BUILD" else "OPTIONAL BUILD",
                                                manifest.versionName,
                                                manifest.versionCode,
                                                manifest.commitSha.ifBlank { manifest.channel },
                                                sizeMb
                                            ),
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            color = if (state.majorUpdateRequired) ViColors.AmberLed else ViColors.CeramicWhite
                                        )
                                        Text(
                                            text = if (state.majorUpdateRequired) {
                                                "This release includes major native changes that require installing a new APK."
                                            } else {
                                                "Presets, tuning & flags apply silently without reinstalling. Install this APK only if you want native binary changes."
                                            },
                                            fontSize = 11.sp,
                                            color = ViColors.AluminumMuted
                                        )
                                        if (manifest.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = manifest.releaseNotes,
                                                fontSize = 12.sp,
                                                color = ViColors.CeramicWhite
                                            )
                                        }
                                        Text(
                                            text = "SHA-256: ${manifest.sha256.take(16)}...",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = ViColors.ReadySage
                                        )
                                    } else {
                                        Text(
                                            text = "Presets, tuning, flags & shader tweaks sync automatically in the background with no reinstall needed.",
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
                                if (manifest != null) {
                                    TextButton(
                                        enabled = !state.isDownloadingUpdate,
                                        onClick = {
                                            if (!OtaUpdateInstaller.canInstallPackages(context)) {
                                                viewModel.setUpdateStatusNote("Enable 'Install unknown apps', then tap again.")
                                                OtaUpdateInstaller.openUnknownSourcesSettings(context)
                                            } else {
                                                viewModel.downloadAndInstallOta { apkFile ->
                                                    OtaUpdateInstaller.launchApkInstaller(context, apkFile)
                                                }
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = if (hasVerifiedApk) "INSTALL NOW" else "DOWNLOAD & INSTALL",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 10.5.sp,
                                            color = ViColors.SignalOrange
                                        )
                                    }
                                } else {
                                    TextButton(
                                        enabled = !state.isCheckingUpdate,
                                        onClick = { viewModel.checkForOtaUpdate(silent = false) }
                                    ) {
                                        Text(
                                            text = if (state.isCheckingUpdate) "CHECKING..." else "CHECK",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            color = ViColors.AmberLed
                                        )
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
    }

    override fun onResume() {
        super.onResume()
        glView?.onResume()
    }

    override fun onPause() {
        glView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        cameraController.shutdown()
        feedbackEngine.release()
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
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
