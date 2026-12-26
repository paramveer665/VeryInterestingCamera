package com.veryinterestingcam.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.color.ToneCurveEvaluator
import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.FrameStyle
import com.veryinterestingcam.app.model.HslBandAdjustment
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.ui.CameraUiState
import com.veryinterestingcam.app.ui.components.ColorSwatchStrip
import com.veryinterestingcam.app.ui.components.HardwareSlider
import com.veryinterestingcam.app.ui.components.ToneCurvePreviewCanvas
import com.veryinterestingcam.app.ui.theme.ViColors

private enum class LabTab(val label: String) {
    TONE("TONE"),
    COLOR("COLOR"),
    HSL("HSL"),
    OPTICS("OPTICS"),
    BURN_IN("BURN-IN")
}

/**
 * Full in-app preset studio for fine-tuning every color, HSL, optical, and burn-in camera setting.
 * Includes Adobe .cube import/export and press-and-hold original compare preview.
 */
@Composable
fun PresetLabScreen(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectPreset: (CameraPreset) -> Unit,
    onUpdateGrade: ((ColorGradeParams) -> ColorGradeParams) -> Unit,
    onUpdateAspect: (AspectRatioMode) -> Unit,
    onUpdateFrame: (FrameStyle) -> Unit,
    onUpdateDateStamp: (Boolean) -> Unit,
    onUpdateDefaultEv: (Float) -> Unit,
    onUpdateName: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onSaveAndApply: () -> Unit,
    onPickTestPhoto: (Uri) -> Unit,
    onExportCube: () -> Unit,
    onImportCube: (cubeText: String, fileName: String) -> Unit,
    onTick: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(LabTab.TONE) }
    var selectedHslBand by remember { mutableIntStateOf(0) }
    var holdOriginal by remember { mutableStateOf(false) }

    val testPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onPickTestPhoto(uri) }

    val cubeImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "IMPORTED"
                    onImportCube(text, rawName)
                }
            } catch (_: Throwable) {
            }
        }
    }

    val draft = state.labDraftPreset
    val g = draft.grade
    val curvePreview = remember(g) { ToneCurveEvaluator.sampleCurvePreview(g, samples = 32) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ViColors.DeckAnodized)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ViColors.MachinedCap)
                    .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(8.dp))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = ViColors.CeramicWhite, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("PRESET LAB", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 14.sp, letterSpacing = 1.4.sp, color = ViColors.CeramicWhite)
                Text("${draft.source.label} · ${draft.name}", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumMuted)
            }
            IconActionChip(Icons.Outlined.FileUpload, "IMP") {
                cubeImportLauncher.launch(arrayOf("*/*"))
            }
            IconActionChip(Icons.Outlined.FileDownload, "EXP", onClick = onExportCube)
        }

        // Top live preview frame (press & hold to view ungraded original)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ViColors.InsetWell)
                .border(1.2.dp, ViColors.BevelHighlight, RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            holdOriginal = true
                            tryAwaitRelease()
                            holdOriginal = false
                        }
                    )
                }
        ) {
            val showBmp = if (holdOriginal) state.labPreviewOriginal else (state.labPreviewGraded ?: state.labPreviewOriginal)
            if (showBmp != null) {
                Image(
                    bitmap = showBmp.asImageBitmap(),
                    contentDescription = "Preset preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Hold-to-compare badge
            Text(
                text = if (holdOriginal) "ORIGINAL" else "HOLD = ORIGINAL",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                color = ViColors.CeramicWhite,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xBB0B0C0E))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )

            // Test photo switcher button
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC0B0C0E))
                    .border(0.8.dp, ViColors.BevelHighlight, RoundedCornerShape(6.dp))
                    .clickable { testPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Outlined.ImageSearch, contentDescription = null, tint = ViColors.CeramicWhite, modifier = Modifier.size(13.dp))
                Text("PHOTO", fontFamily = FontFamily.Monospace, fontSize = 8.5.sp, color = ViColors.CeramicWhite)
            }

            ToneCurvePreviewCanvas(
                samples = curvePreview,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(width = 86.dp, height = 56.dp),
                accentColor = Color(draft.accentColorHex or 0xFF000000L)
            )
        }

        // Preset selector carousel + manage actions
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.presets, key = { it.id }) { preset ->
                val active = preset.id == draft.id
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) ViColors.MachinedCap else ViColors.DeckAnodized)
                        .border(
                            width = if (active) 1.5.dp else 1.dp,
                            color = if (active) Color(preset.accentColorHex or 0xFF000000L) else ViColors.BevelHighlight.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable { onSelectPreset(preset) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = preset.name,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted
                    )
                    ColorSwatchStrip(paletteHex = preset.paletteHex, swatchSize = 8.dp)
                }
            }
        }

        // Category tab bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(ViColors.InsetWell)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.6f), RoundedCornerShape(9.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LabTab.entries.forEach { tab ->
                val active = activeTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) ViColors.SignalOrange else Color.Transparent)
                        .clickable { activeTab = tab }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        color = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted
                    )
                }
            }
        }

        // Tuning sliders area
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ViColors.DeckAnodized)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (activeTab) {
                LabTab.TONE -> {
                    HardwareSlider("EXPOSURE (EV)", g.exposureEv, -2f..2f, { v -> onUpdateGrade { it.copy(exposureEv = v) } }, formatValue = { String.format("%+.2f EV", it) }, onTick = onTick)
                    HardwareSlider("CONTRAST", g.contrast, -1f..1f, { v -> onUpdateGrade { it.copy(contrast = v) } }, onTick = onTick)
                    HardwareSlider("HIGHLIGHTS", g.highlights, -1f..1f, { v -> onUpdateGrade { it.copy(highlights = v) } }, onTick = onTick)
                    HardwareSlider("SHADOWS", g.shadows, -1f..1f, { v -> onUpdateGrade { it.copy(shadows = v) } }, onTick = onTick)
                    HardwareSlider("WHITES", g.whites, -1f..1f, { v -> onUpdateGrade { it.copy(whites = v) } }, onTick = onTick)
                    HardwareSlider("BLACKS", g.blacks, -1f..1f, { v -> onUpdateGrade { it.copy(blacks = v) } }, onTick = onTick)
                    HardwareSlider("MATTE FADE", g.fade, 0f..0.35f, { v -> onUpdateGrade { it.copy(fade = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    HardwareSlider("HL ROLL-OFF", g.highlightRolloff, 0f..1f, { v -> onUpdateGrade { it.copy(highlightRolloff = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                }

                LabTab.COLOR -> {
                    HardwareSlider("TEMPERATURE", g.temperature, -1f..1f, { v -> onUpdateGrade { it.copy(temperature = v) } }, onTick = onTick)
                    HardwareSlider("TINT (G↔M)", g.tint, -1f..1f, { v -> onUpdateGrade { it.copy(tint = v) } }, onTick = onTick)
                    HardwareSlider("VIBRANCE", g.vibrance, -1f..1f, { v -> onUpdateGrade { it.copy(vibrance = v) } }, onTick = onTick)
                    HardwareSlider("SATURATION", g.saturation, -1f..1f, { v -> onUpdateGrade { it.copy(saturation = v) } }, onTick = onTick)
                    HardwareSlider("SKIN PROTECT", g.skinProtection, 0f..1f, { v -> onUpdateGrade { it.copy(skinProtection = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SILVER MONOCHROME", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ViColors.AluminumMuted)
                        Switch(
                            checked = g.monochrome,
                            onCheckedChange = { checked -> onUpdateGrade { it.copy(monochrome = checked) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = ViColors.CeramicWhite, checkedTrackColor = ViColors.SignalOrange)
                        )
                    }
                    HardwareSlider("SHADOW HUE°", g.splitTone.shadowHueDeg, 0f..360f, { v -> onUpdateGrade { it.copy(splitTone = it.splitTone.copy(shadowHueDeg = v)) } }, formatValue = { "${it.toInt()}°" })
                    HardwareSlider("SHADOW STRENGTH", g.splitTone.shadowStrength, 0f..1f, { v -> onUpdateGrade { it.copy(splitTone = it.splitTone.copy(shadowStrength = v)) } }, formatValue = { "${(it * 100).toInt()}%" })
                    HardwareSlider("HIGHLIGHT HUE°", g.splitTone.highlightHueDeg, 0f..360f, { v -> onUpdateGrade { it.copy(splitTone = it.splitTone.copy(highlightHueDeg = v)) } }, formatValue = { "${it.toInt()}°" })
                    HardwareSlider("HIGHLIGHT STRENGTH", g.splitTone.highlightStrength, 0f..1f, { v -> onUpdateGrade { it.copy(splitTone = it.splitTone.copy(highlightStrength = v)) } }, formatValue = { "${(it * 100).toInt()}%" })
                }

                LabTab.HSL -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        HslBandAdjustment.BAND_NAMES.forEachIndexed { idx, name ->
                            val selected = selectedHslBand == idx
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ViColors.MachinedCap else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (selected) Color(HslBandAdjustment.BAND_SWATCH_HEX[idx]) else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { selectedHslBand = idx }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(HslBandAdjustment.BAND_SWATCH_HEX[idx]))
                                )
                                Text(name, fontFamily = FontFamily.Monospace, fontSize = 8.sp, color = ViColors.CeramicWhite)
                            }
                        }
                    }

                    val band = g.hslBands.getOrElse(selectedHslBand) { HslBandAdjustment() }
                    val accent = Color(HslBandAdjustment.BAND_SWATCH_HEX[selectedHslBand])
                    HardwareSlider(
                        label = "${HslBandAdjustment.BAND_NAMES[selectedHslBand]} HUE SHIFT",
                        value = band.hueShiftDeg,
                        valueRange = -30f..30f,
                        accentColor = accent,
                        formatValue = { String.format("%+.0f°", it) },
                        onValueChange = { v ->
                            onUpdateGrade { cur ->
                                val list = cur.hslBands.toMutableList()
                                list[selectedHslBand] = list[selectedHslBand].copy(hueShiftDeg = v)
                                cur.copy(hslBands = list)
                            }
                        },
                        onTick = onTick
                    )
                    HardwareSlider(
                        label = "${HslBandAdjustment.BAND_NAMES[selectedHslBand]} SATURATION",
                        value = band.saturation,
                        valueRange = -1f..1f,
                        accentColor = accent,
                        onValueChange = { v ->
                            onUpdateGrade { cur ->
                                val list = cur.hslBands.toMutableList()
                                list[selectedHslBand] = list[selectedHslBand].copy(saturation = v)
                                cur.copy(hslBands = list)
                            }
                        },
                        onTick = onTick
                    )
                    HardwareSlider(
                        label = "${HslBandAdjustment.BAND_NAMES[selectedHslBand]} LUMINANCE",
                        value = band.luminance,
                        valueRange = -1f..1f,
                        accentColor = accent,
                        onValueChange = { v ->
                            onUpdateGrade { cur ->
                                val list = cur.hslBands.toMutableList()
                                list[selectedHslBand] = list[selectedHslBand].copy(luminance = v)
                                cur.copy(hslBands = list)
                            }
                        },
                        onTick = onTick
                    )
                }

                LabTab.OPTICS -> {
                    HardwareSlider("FILM GRAIN", g.grainAmount, 0f..1f, { v -> onUpdateGrade { it.copy(grainAmount = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    HardwareSlider("GRAIN SIZE", g.grainSize, 0.5f..2.0f, { v -> onUpdateGrade { it.copy(grainSize = v) } }, formatValue = { String.format("%.2f×", it) }, onTick = onTick)
                    HardwareSlider("HALATION GLOW", g.halation, 0f..1f, { v -> onUpdateGrade { it.copy(halation = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    HardwareSlider("OPTICAL BLOOM", g.bloom, 0f..1f, { v -> onUpdateGrade { it.copy(bloom = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    HardwareSlider("OPTICAL VIGNETTE", g.vignette, 0f..1f, { v -> onUpdateGrade { it.copy(vignette = v) } }, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    HardwareSlider("CLARITY", g.clarity, -1f..1f, { v -> onUpdateGrade { it.copy(clarity = v) } }, onTick = onTick)
                    if (state.labDraftLut != null) {
                        HardwareSlider("3D LUT STRENGTH", g.lutStrength, 0f..1f, { v -> onUpdateGrade { it.copy(lutStrength = v) } }, accentColor = ViColors.SkyLut, formatValue = { "${(it * 100).toInt()}%" }, onTick = onTick)
                    }
                }

                LabTab.BURN_IN -> {
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = onUpdateName,
                        label = { Text("PRESET NAME", fontFamily = FontFamily.Monospace, fontSize = 10.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ViColors.SignalOrange,
                            unfocusedBorderColor = ViColors.BevelHighlight,
                            focusedTextColor = ViColors.CeramicWhite,
                            unfocusedTextColor = ViColors.CeramicWhite,
                            focusedContainerColor = ViColors.InsetWell,
                            unfocusedContainerColor = ViColors.InsetWell
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("BURN-IN ASPECT RATIO", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = ViColors.AluminumMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AspectRatioMode.entries.forEach { mode ->
                            val active = draft.cameraSettings.aspectRatio == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (active) ViColors.SignalOrange else ViColors.InsetWell)
                                    .border(0.8.dp, if (active) ViColors.SignalOrange else ViColors.BevelHighlight, RoundedCornerShape(7.dp))
                                    .clickable { onUpdateAspect(mode) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(mode.label, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = ViColors.CeramicWhite)
                            }
                        }
                    }

                    Text("BURN-IN PRINT BORDER", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = ViColors.AluminumMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FrameStyle.entries.forEach { style ->
                            val active = draft.cameraSettings.frameStyle == style
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (active) ViColors.SignalOrange else ViColors.InsetWell)
                                    .border(0.8.dp, if (active) ViColors.SignalOrange else ViColors.BevelHighlight, RoundedCornerShape(7.dp))
                                    .clickable { onUpdateFrame(style) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(style.label, fontFamily = FontFamily.Monospace, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = ViColors.CeramicWhite)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("QUARTZ DATE STAMP", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ViColors.CeramicWhite)
                            Text("Burns '26 12 25 glow into bottom-right", fontSize = 11.sp, color = ViColors.AluminumMuted)
                        }
                        Switch(
                            checked = draft.cameraSettings.burnDateStamp,
                            onCheckedChange = onUpdateDateStamp,
                            colors = SwitchDefaults.colors(checkedThumbColor = ViColors.CeramicWhite, checkedTrackColor = ViColors.AmberLed)
                        )
                    }

                    HardwareSlider(
                        label = "DEFAULT EV BIAS",
                        value = draft.cameraSettings.defaultEvBias,
                        valueRange = -2f..2f,
                        onValueChange = onUpdateDefaultEv,
                        formatValue = { String.format("%+.1f EV", it) },
                        onTick = onTick
                    )
                }
            }
        }

        // Bottom actions bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconActionChip(Icons.Outlined.ContentCopy, "DUP", onClick = onDuplicate)
            if (draft.source != PresetSource.BUILT_IN) {
                IconActionChip(Icons.Outlined.DeleteOutline, "DEL", tint = ViColors.DangerRed, onClick = onDelete)
            }
            Button(
                onClick = onSaveAndApply,
                colors = ButtonDefaults.buttonColors(containerColor = ViColors.SignalOrange),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text(
                    text = if (draft.source == PresetSource.BUILT_IN) "SAVE AS COPY & SHOOT" else "APPLY & SHOOT",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun IconActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = ViColors.CeramicWhite,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ViColors.MachinedCap)
            .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = tint)
    }
}
