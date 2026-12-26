package com.veryinterestingcam.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.ui.CameraUiState
import com.veryinterestingcam.app.ui.TasteMode
import com.veryinterestingcam.app.ui.components.ColorSwatchStrip
import com.veryinterestingcam.app.ui.components.TelemetryStatCard
import com.veryinterestingcam.app.ui.components.ToneCurvePreviewCanvas
import com.veryinterestingcam.app.ui.theme.ViColors

/**
 * Dual-mode Taste Matcher:
 * 1) Multi-photo taste learning (1–5 edited images from phone gallery)
 * 2) Before / After pair exact 3D LUT calibration
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasteMatcherScreen(
    state: CameraUiState,
    onBack: () -> Unit,
    onModeChange: (TasteMode) -> Unit,
    onTastePhotosPicked: (List<Uri>) -> Unit,
    onClearTastePhotos: () -> Unit,
    onTasteNameChange: (String) -> Unit,
    onAnalyzeTaste: () -> Unit,
    onSaveTastePreset: () -> Unit,
    onBeforePicked: (Uri) -> Unit,
    onAfterPicked: (Uri) -> Unit,
    onLutNameChange: (String) -> Unit,
    onCalibrateLut: () -> Unit,
    onSaveLutPreset: () -> Unit
) {
    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) onTastePhotosPicked(uris)
    }

    val beforePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onBeforePicked(uri)
    }

    val afterPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAfterPicked(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ViColors.DeckAnodized)
                .border(0.8.dp, ViColors.BevelHighlight.copy(alpha = 0.6f))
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
                Text(
                    text = "TASTE MATCHER",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    letterSpacing = 1.4.sp,
                    color = ViColors.CeramicWhite
                )
                Text(
                    text = "LEARN YOUR EDITING LOOK & BURN IT IN CAMERA",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    letterSpacing = 0.7.sp,
                    color = ViColors.AluminumMuted
                )
            }
        }

        // Mode switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ViColors.InsetWell)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TasteMode.entries.forEach { mode ->
                val active = state.tasteMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (active) ViColors.SignalOrange else Color.Transparent)
                        .clickable { onModeChange(mode) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.tasteMode == TasteMode.MULTI_PHOTO) {
                MultiPhotoSection(
                    state = state,
                    onPickPhotos = {
                        multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClear = onClearTastePhotos,
                    onNameChange = onTasteNameChange,
                    onAnalyze = onAnalyzeTaste,
                    onSave = onSaveTastePreset
                )
            } else {
                BeforeAfterSection(
                    state = state,
                    onPickBefore = {
                        beforePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onPickAfter = {
                        afterPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onNameChange = onLutNameChange,
                    onCalibrate = onCalibrateLut,
                    onSave = onSaveLutPreset
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiPhotoSection(
    state: CameraUiState,
    onPickPhotos: () -> Unit,
    onClear: () -> Unit,
    onNameChange: (String) -> Unit,
    onAnalyze: () -> Unit,
    onSave: () -> Unit
) {
    HardwarePanel(title = "1 · SELECT 1–5 EDITED PHOTOS FROM YOUR PHONE") {
        if (state.tasteThumbnails.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ViColors.InsetWell)
                    .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(10.dp))
                    .clickable { onPickPhotos() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, tint = ViColors.SignalOrange, modifier = Modifier.size(30.dp))
                    Text(
                        text = "PICK YOUR FAVORITE EDITED PHOTOS",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = ViColors.CeramicWhite
                    )
                    Text(
                        text = "Analyzes color palette, fade, grain, warmth & HSL",
                        fontSize = 11.sp,
                        color = ViColors.AluminumMuted
                    )
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.tasteThumbnails) { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Edited sample",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(86.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(10.dp))
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniActionButton("CHANGE PHOTOS", Icons.Outlined.AddPhotoAlternate, onPickPhotos, Modifier.weight(1f))
                MiniActionButton("CLEAR", Icons.Outlined.Clear, onClear)
            }
        }

        Button(
            onClick = onAnalyze,
            enabled = state.selectedTasteUris.isNotEmpty() && !state.isAnalyzingTaste,
            colors = ButtonDefaults.buttonColors(containerColor = ViColors.SignalOrange),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            if (state.isAnalyzingTaste) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ViColors.CeramicWhite, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("ANALYZING TASTE...", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            } else {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("ANALYZE MY TASTE", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
        }
    }

    val result = state.tasteResult
    if (result != null) {
        HardwarePanel(title = "2 · EXTRACTED TASTE PROFILE") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TelemetryStatCard(
                    label = "CONSISTENCY",
                    value = "${result.consistencyScore.toInt()}%",
                    accentColor = if (result.consistencyScore >= 70f) ViColors.ReadySage else ViColors.AmberLed,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = "SAMPLES",
                    value = "${result.photoCount} IMG",
                    accentColor = ViColors.SkyLut,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = "FADE",
                    value = "${(result.preset.grade.fade * 100).toInt()}%",
                    accentColor = ViColors.CeramicWhite,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("SIGNATURE PALETTE", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumDim)
                    ColorSwatchStrip(paletteHex = result.paletteHex, swatchSize = 24.dp)
                }
                ToneCurvePreviewCanvas(
                    samples = result.toneCurvePreview,
                    modifier = Modifier
                        .width(120.dp)
                        .height(74.dp),
                    accentColor = Color(result.preset.accentColorHex or 0xFF000000L)
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                result.styleTags.forEach { tag ->
                    Text(
                        text = tag,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = ViColors.CeramicWhite,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ViColors.MachinedCap)
                            .border(0.8.dp, ViColors.BevelHighlight, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (state.tastePreviewOriginal != null && state.tastePreviewGraded != null) {
                Text("LIVE TEST PATCH · BEFORE / AFTER", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumDim)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewCard("ORIGINAL", state.tastePreviewOriginal, Modifier.weight(1f))
                    PreviewCard("TASTE BURN-IN", state.tastePreviewGraded, Modifier.weight(1f), highlight = true)
                }
            }

            PresetNameInput(value = state.tastePresetName, onValueChange = onNameChange)

            Button(
                onClick = onSave,
                colors = ButtonDefaults.buttonColors(containerColor = ViColors.ReadySage, contentColor = ViColors.InsetWell),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text("SAVE & BURN IN CAMERA", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BeforeAfterSection(
    state: CameraUiState,
    onPickBefore: () -> Unit,
    onPickAfter: () -> Unit,
    onNameChange: (String) -> Unit,
    onCalibrate: () -> Unit,
    onSave: () -> Unit
) {
    HardwarePanel(title = "1 · PICK ORIGINAL & YOUR EDITED COPY") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PhotoPickerWell(
                label = "BEFORE (RAW)",
                bitmap = state.beforeThumb,
                onClick = onPickBefore,
                modifier = Modifier.weight(1f)
            )
            PhotoPickerWell(
                label = "AFTER (EDITED)",
                bitmap = state.afterThumb,
                onClick = onPickAfter,
                accent = ViColors.SignalOrange,
                modifier = Modifier.weight(1f)
            )
        }

        Button(
            onClick = onCalibrate,
            enabled = state.beforeUri != null && state.afterUri != null && !state.isCalibratingLut,
            colors = ButtonDefaults.buttonColors(containerColor = ViColors.SignalOrange),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            if (state.isCalibratingLut) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ViColors.CeramicWhite, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("FITTING 17³ 3D LUT...", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            } else {
                Text("CALIBRATE EXACT 3D LUT", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
        }
    }

    val cal = state.lutCalibrationResult
    if (cal != null) {
        HardwarePanel(title = "2 · 3D LUT CALIBRATION RESULT") {
            cal.warningMessage?.let { warn ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ViColors.AmberLed.copy(alpha = 0.14f))
                        .border(1.dp, ViColors.AmberLed.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ViColors.AmberLed, modifier = Modifier.size(18.dp))
                    Text(warn, fontSize = 11.sp, color = ViColors.AmberLed)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryStatCard(
                    label = "PSNR MATCH",
                    value = String.format("%.1f dB", cal.psnrDb),
                    accentColor = if (cal.psnrDb >= 28f) ViColors.ReadySage else ViColors.AmberLed,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = "MEAN ΔE",
                    value = String.format("%.1f", cal.meanDeltaE),
                    accentColor = if (cal.meanDeltaE <= 3.5f) ViColors.ReadySage else ViColors.AmberLed,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = "GAMUT",
                    value = String.format("%.0f%%", cal.coveragePercent),
                    accentColor = ViColors.SkyLut,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.afterThumb != null && state.lutMatchedPreview != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewCard("YOUR EDIT", state.afterThumb, Modifier.weight(1f))
                    PreviewCard("LUT OUTPUT", state.lutMatchedPreview, Modifier.weight(1f), highlight = true)
                }
            }

            PresetNameInput(value = state.lutPresetName, onValueChange = onNameChange)

            Button(
                onClick = onSave,
                colors = ButtonDefaults.buttonColors(containerColor = ViColors.SkyLut, contentColor = ViColors.InsetWell),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text("LOAD 3D LUT INTO CAMERA", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun HardwarePanel(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ViColors.DeckAnodized)
            .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.0.sp,
            color = ViColors.AluminumMuted
        )
        content()
    }
}

@Composable
private fun PhotoPickerWell(
    label: String,
    bitmap: android.graphics.Bitmap?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = ViColors.BevelHighlight
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumDim)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(ViColors.InsetWell)
                .border(1.2.dp, accent, RoundedCornerShape(10.dp))
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, tint = ViColors.AluminumMuted, modifier = Modifier.size(28.dp))
                    Text("TAP TO PICK", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumDim)
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(
    label: String,
    bitmap: android.graphics.Bitmap,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            color = if (highlight) ViColors.SignalOrange else ViColors.AluminumDim
        )
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    width = if (highlight) 1.5.dp else 1.dp,
                    color = if (highlight) ViColors.SignalOrange else ViColors.BevelHighlight,
                    shape = RoundedCornerShape(8.dp)
                )
        )
    }
}

@Composable
private fun PresetNameInput(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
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
}

@Composable
private fun MiniActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ViColors.MachinedCap)
            .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = ViColors.CeramicWhite, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = ViColors.CeramicWhite)
    }
}
