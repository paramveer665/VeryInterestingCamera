package com.veryinterestingcam.app.ui.screens

import android.opengl.GLSurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.veryinterestingcam.app.gl.CameraGlRenderer
import com.veryinterestingcam.app.model.FlashModeOption
import com.veryinterestingcam.app.ui.CameraUiState
import com.veryinterestingcam.app.ui.DialMode
import com.veryinterestingcam.app.ui.components.ColorSwatchStrip
import com.veryinterestingcam.app.ui.components.KnurledDialWheel
import com.veryinterestingcam.app.ui.components.PhysicalToggleButton
import com.veryinterestingcam.app.ui.components.TactileShutterButton
import com.veryinterestingcam.app.ui.components.ViewfinderOverlay
import com.veryinterestingcam.app.ui.theme.ViColors
import kotlinx.coroutines.delay

/**
 * Primary tactile hardware camera screen with knurled dial deck and live OpenGL ES 3.0 viewfinder.
 */
@Composable
fun CameraScreen(
    state: CameraUiState,
    glRenderer: CameraGlRenderer,
    onCreateGlView: () -> GLSurfaceView,
    onFocusTap: (normX: Float, normY: Float) -> Unit,
    onZoomChange: (Float) -> Unit,
    onCycleFlash: () -> Unit,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleSplit: () -> Unit,
    onSplitPositionChange: (Float) -> Unit,
    onToggleSound: () -> Unit,
    onToggleHighlightProtect: () -> Unit,
    onToggleAeAwbLock: () -> Unit,
    onCyclePreProcessing: () -> Unit,
    onToggleRawDng: () -> Unit,
    onToggleCleanMaster: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleZebra: () -> Unit,
    onSwitchCamera: () -> Unit,
    onSelectDialMode: (DialMode) -> Unit,
    onDialStep: (Int) -> Unit,
    onShutterClick: () -> Unit,
    onOpenTasteMatch: () -> Unit,
    onOpenPresetLab: () -> Unit,
    onOpenFilmRoll: () -> Unit,
    onOpenOtaUpdate: () -> Unit,
    onOpenDebugVersions: () -> Unit = {}
) {
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1400L)
            focusPoint = null
        }
    }

    // Keep live GL renderer synchronized with Compose state (avoid doubling hardware EV)
    LaunchedEffect(
        state.activePreset,
        state.activeLut,
        state.evBias,
        state.supportsHardwareEv,
        state.highlightProtectEnabled,
        state.zebraEnabled,
        state.splitCompareEnabled,
        state.splitComparePosition,
        state.isFrontCamera
    ) {
        glRenderer.activeGrade = state.activePreset.grade
        glRenderer.digitalEvFallback = if (state.supportsHardwareEv) 0f else state.evBias
        glRenderer.highlightProtect = state.highlightProtectEnabled
        glRenderer.zebraEnabled = state.zebraEnabled
        glRenderer.updateLut(state.activeLut)
        glRenderer.splitCompareEnabled = state.splitCompareEnabled
        glRenderer.splitComparePosition = state.splitComparePosition
        glRenderer.isFrontCamera = state.isFrontCamera
        glRenderer.targetAspectRatio = state.activePreset.cameraSettings.aspectRatio.portraitAspectRatio()
    }

    var glSurfaceViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            glSurfaceViewRef?.onPause()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Top Hardware Quick-Switch Rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ViColors.DeckAnodized)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val flashIcon = when (state.flashMode) {
                FlashModeOption.OFF -> Icons.Outlined.FlashOff
                FlashModeOption.AUTO -> Icons.Outlined.FlashAuto
                FlashModeOption.ON -> Icons.Outlined.FlashOn
                FlashModeOption.TORCH -> Icons.Outlined.FlashlightOn
            }
            PhysicalToggleButton(
                label = state.flashMode.label,
                active = state.flashMode != FlashModeOption.OFF,
                icon = flashIcon,
                ledColor = ViColors.AmberLed,
                compact = true,
                onClick = onCycleFlash
            )
            PhysicalToggleButton(
                label = state.gridMode.label,
                active = state.gridMode.name != "OFF",
                icon = Icons.Outlined.GridOn,
                compact = true,
                onClick = onCycleGrid
            )
            PhysicalToggleButton(
                label = if (state.timerSeconds == 0) "OFF" else "${state.timerSeconds}S",
                active = state.timerSeconds > 0,
                icon = Icons.Outlined.Timer,
                ledColor = ViColors.AmberLed,
                compact = true,
                onClick = onCycleTimer
            )
            PhysicalToggleButton(
                label = "",
                active = state.splitCompareEnabled,
                icon = Icons.Outlined.Compare,
                ledColor = ViColors.SignalOrange,
                compact = true,
                onClick = onToggleSplit
            )
            PhysicalToggleButton(
                label = "",
                active = state.soundEnabled,
                icon = if (state.soundEnabled) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                ledColor = ViColors.ReadySage,
                compact = true,
                onClick = onToggleSound
            )
            PhysicalToggleButton(
                label = "",
                active = state.isFrontCamera,
                icon = Icons.Outlined.Cameraswitch,
                ledColor = ViColors.SkyLut,
                compact = true,
                onClick = onSwitchCamera
            )
        }

        // 1b. Optics, RAW & Light Metering Rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ViColors.DeckAnodized)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PhysicalToggleButton(
                label = "HL",
                active = state.highlightProtectEnabled,
                ledColor = ViColors.AmberLed,
                compact = true,
                onClick = onToggleHighlightProtect
            )
            PhysicalToggleButton(
                label = "AE-L",
                active = state.aeAwbLocked,
                ledColor = ViColors.SignalOrange,
                compact = true,
                onClick = onToggleAeAwbLock
            )
            PhysicalToggleButton(
                label = state.preProcessingMode.label,
                active = state.preProcessingMode.name != "STANDARD",
                ledColor = ViColors.ReadySage,
                compact = true,
                onClick = onCyclePreProcessing
            )
            PhysicalToggleButton(
                label = if (state.supportsRawDng) "RAW+J" else "MSTR",
                active = if (state.supportsRawDng) state.rawDngEnabled else state.saveCleanMaster,
                ledColor = ViColors.SkyLut,
                compact = true,
                onClick = if (state.supportsRawDng) onToggleRawDng else onToggleCleanMaster
            )
            PhysicalToggleButton(
                label = "HIST",
                active = state.histogramEnabled,
                ledColor = ViColors.ReadySage,
                compact = true,
                onClick = onToggleHistogram
            )
            PhysicalToggleButton(
                label = "ZBR",
                active = state.zebraEnabled,
                ledColor = ViColors.DangerRed,
                compact = true,
                onClick = onToggleZebra
            )
            val showUpdateBadge = state.majorUpdateRequired ||
                !state.pendingHotReleaseVersion.isNullOrBlank() ||
                (state.liveFeatureFlags.showMinorOtaBadge && state.availableUpdate != null)
            PhysicalToggleButton(
                label = if (showUpdateBadge) "OTA!" else "OTA",
                active = showUpdateBadge || state.isDownloadingUpdate,
                ledColor = if (showUpdateBadge) ViColors.AmberLed else ViColors.ReadySage,
                compact = true,
                onClick = onOpenOtaUpdate
            )
            if (state.isDebugBuild) {
                PhysicalToggleButton(
                    label = "VER",
                    active = true,
                    ledColor = ViColors.AmberLed,
                    compact = true,
                    onClick = onOpenDebugVersions
                )
            }
        }

        // 2. Recessed Live OpenGL ES 3.0 Viewfinder
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ViColors.InsetWell)
                .border(1.5.dp, ViColors.BevelHighlight, RoundedCornerShape(16.dp))
                .pointerInput(state.minZoom, state.maxZoom) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            onZoomChange((state.zoomRatio * zoom).coerceIn(state.minZoom, state.maxZoom))
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        focusPoint = Offset(nx, ny)
                        onFocusTap(nx, ny)
                    }
                }
        ) {
            AndroidView(
                factory = {
                    onCreateGlView().also { view ->
                        glSurfaceViewRef = view
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    view.requestRender()
                }
            )

            ViewfinderOverlay(
                presetName = state.activePreset.name,
                hasLut = state.activeLut != null && state.activePreset.grade.lutStrength > 0.01f,
                aspectRatio = state.activePreset.cameraSettings.aspectRatio,
                gridMode = state.gridMode,
                evBias = state.evBias,
                zoomRatio = state.zoomRatio,
                focusPointNorm = focusPoint,
                splitCompareEnabled = state.splitCompareEnabled,
                splitPosition = state.splitComparePosition,
                onSplitPositionChange = onSplitPositionChange,
                countdownSeconds = state.countdownRemaining,
                shutterPulse = state.shutterPulse,
                histogramEnabled = state.histogramEnabled,
                telemetry = state.lightTelemetry
            )
        }

        // 3. Machined Control Deck: Mode Pills + Knurled Dial Wheel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF23262C), ViColors.DeckAnodized)
                    )
                )
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DialMode.entries.forEach { mode ->
                        val active = state.dialMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) ViColors.SignalOrange else ViColors.InsetWell)
                                .border(
                                    0.8.dp,
                                    if (active) ViColors.SignalOrange else ViColors.BevelHighlight.copy(alpha = 0.5f),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { onSelectDialMode(mode) }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = mode.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 8.5.sp,
                                fontWeight = if (active) FontWeight.Black else FontWeight.Medium,
                                color = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted
                            )
                        }
                    }
                }
                ColorSwatchStrip(paletteHex = state.activePreset.paletteHex, swatchSize = 11.dp)
            }

            val presetIdx = state.presets.indexOfFirst { it.id == state.activePreset.id }.coerceAtLeast(0)
            val dialMeta = when (state.dialMode) {
                DialMode.PRESET -> Triple(
                    "${presetIdx + 1}/${state.presets.size}",
                    state.activePreset.name,
                    state.activePreset.source.label
                )
                DialMode.EV -> Triple("-2.0", String.format("EV %+.1f", state.evBias), "+2.0")
                DialMode.WARM -> Triple("COOL", String.format("WB %+.2f", state.activePreset.grade.temperature), "WARM")
                DialMode.GRAIN -> Triple("CLEAN", String.format("GRN %d%%", (state.activePreset.grade.grainAmount * 100).toInt()), "FILM")
                DialMode.LUT -> Triple("0%", String.format("LUT %d%%", (state.activePreset.grade.lutStrength * 100).toInt()), "100%")
                DialMode.ZOOM -> Triple(
                    String.format("%.1f×", state.minZoom),
                    String.format("%.1f×", state.zoomRatio),
                    String.format("%.1f×", state.maxZoom)
                )
            }
            val normVal = when (state.dialMode) {
                DialMode.PRESET -> if (state.presets.size > 1) presetIdx.toFloat() / (state.presets.size - 1) else 0.5f
                DialMode.EV -> (state.evBias + 2f) / 4f
                DialMode.WARM -> (state.activePreset.grade.temperature + 1f) / 2f
                DialMode.GRAIN -> state.activePreset.grade.grainAmount
                DialMode.LUT -> state.activePreset.grade.lutStrength
                DialMode.ZOOM -> ((state.zoomRatio - state.minZoom) / (state.maxZoom - state.minZoom).coerceAtLeast(0.1f))
            }

            KnurledDialWheel(
                valueNormalized = normVal,
                stepCount = state.presets.size,
                onStepDelta = onDialStep,
                accentColor = Color(state.activePreset.accentColorHex or 0xFF000000L),
                labelLeft = dialMeta.first,
                labelCenter = dialMeta.second,
                labelRight = dialMeta.third,
                pxPerDetent = state.liveTuning.dialPxPerDetent
            )
        }

        // 4. Bottom Shutter Deck: Film Roll Thumb | Tactile Shutter | Taste + Lab
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ViColors.DeckAnodized)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Film Roll thumbnail well + aspect pill
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ViColors.InsetWell)
                        .border(1.5.dp, ViColors.BevelHighlight, RoundedCornerShape(10.dp))
                        .clickable { onOpenFilmRoll() },
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = state.lastShotThumbnail
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Film roll",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "ROLL",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            color = ViColors.AluminumDim
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ViColors.MachinedCap)
                        .border(0.8.dp, ViColors.BevelHighlight, RoundedCornerShape(5.dp))
                        .clickable { onCycleAspect() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.activePreset.cameraSettings.aspectRatio.label,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ViColors.CeramicWhite
                    )
                }
            }

            // Giant two-stage hardware shutter button
            TactileShutterButton(
                isBurning = state.isBurningCapture,
                countdownSeconds = state.countdownRemaining,
                onClick = onShutterClick,
                size = 78.dp
            )

            // Machined Taste Matcher & Preset Lab shortcuts
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End
            ) {
                DeckActionKey(
                    label = "TASTE",
                    icon = Icons.Outlined.AutoAwesome,
                    accent = ViColors.SignalOrange,
                    onClick = onOpenTasteMatch
                )
                DeckActionKey(
                    label = "LAB",
                    icon = Icons.Outlined.Tune,
                    accent = ViColors.SkyLut,
                    onClick = onOpenPresetLab
                )
            }
        }
    }
}

@Composable
private fun DeckActionKey(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .width(86.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF32363E), Color(0xFF21242A)))
            )
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            color = ViColors.CeramicWhite
        )
    }
}
