package com.veryinterestingcam.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.color.LightMeterTelemetry
import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.GridMode
import com.veryinterestingcam.app.ui.theme.ViColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Viewfinder matte aspect-ratio framing, rule-of-thirds/golden/crosshair grid,
 * tap-to-focus bracket reticle, live split-compare handle, shutter pulse, and LCD telemetry badge.
 */
@Composable
fun ViewfinderOverlay(
    presetName: String,
    hasLut: Boolean,
    aspectRatio: AspectRatioMode,
    gridMode: GridMode,
    evBias: Float,
    zoomRatio: Float,
    focusPointNorm: Offset?,
    splitCompareEnabled: Boolean,
    splitPosition: Float,
    onSplitPositionChange: (Float) -> Unit,
    countdownSeconds: Int,
    shutterPulse: Boolean,
    histogramEnabled: Boolean = false,
    telemetry: LightMeterTelemetry? = null,
    modifier: Modifier = Modifier
) {
    val pulseAlpha by animateFloatAsState(
        targetValue = if (shutterPulse) 0.92f else 0f,
        animationSpec = tween(durationMillis = if (shutterPulse) 45 else 180),
        label = "shutterBlink"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cropRect = computeAspectRect(w, h, aspectRatio.portraitAspectRatio())

            // Matte letterbox/pillarbox mask showing exact burn-in crop area
            val matte = Color(0xCC0B0C0E)
            if (cropRect.top > 1f) {
                drawRect(matte, Offset.Zero, androidx.compose.ui.geometry.Size(w, cropRect.top))
                drawRect(matte, Offset(0f, cropRect.bottom), androidx.compose.ui.geometry.Size(w, h - cropRect.bottom))
            }
            if (cropRect.left > 1f) {
                drawRect(matte, Offset(0f, cropRect.top), androidx.compose.ui.geometry.Size(cropRect.left, cropRect.height))
                drawRect(matte, Offset(cropRect.right, cropRect.top), androidx.compose.ui.geometry.Size(w - cropRect.right, cropRect.height))
            }

            // Crisp corner ticks on crop frame
            val tickLen = 14.dp.toPx()
            val frameColor = Color.White.copy(alpha = 0.42f)
            val sW = 1.4.dp.toPx()
            // Top-left
            drawLine(frameColor, Offset(cropRect.left, cropRect.top), Offset(cropRect.left + tickLen, cropRect.top), sW)
            drawLine(frameColor, Offset(cropRect.left, cropRect.top), Offset(cropRect.left, cropRect.top + tickLen), sW)
            // Top-right
            drawLine(frameColor, Offset(cropRect.right, cropRect.top), Offset(cropRect.right - tickLen, cropRect.top), sW)
            drawLine(frameColor, Offset(cropRect.right, cropRect.top), Offset(cropRect.right, cropRect.top + tickLen), sW)
            // Bottom-left
            drawLine(frameColor, Offset(cropRect.left, cropRect.bottom), Offset(cropRect.left + tickLen, cropRect.bottom), sW)
            drawLine(frameColor, Offset(cropRect.left, cropRect.bottom), Offset(cropRect.left, cropRect.bottom - tickLen), sW)
            // Bottom-right
            drawLine(frameColor, Offset(cropRect.right, cropRect.bottom), Offset(cropRect.right - tickLen, cropRect.bottom), sW)
            drawLine(frameColor, Offset(cropRect.right, cropRect.bottom), Offset(cropRect.right, cropRect.bottom - tickLen), sW)

            // Grid overlays inside the active crop rectangle
            val gridColor = Color.White.copy(alpha = 0.24f)
            when (gridMode) {
                GridMode.THIRDS -> {
                    for (i in 1..2) {
                        val x = cropRect.left + cropRect.width * i / 3f
                        val y = cropRect.top + cropRect.height * i / 3f
                        drawLine(gridColor, Offset(x, cropRect.top), Offset(x, cropRect.bottom), 1f)
                        drawLine(gridColor, Offset(cropRect.left, y), Offset(cropRect.right, y), 1f)
                    }
                }
                GridMode.GOLDEN -> {
                    val ratios = floatArrayOf(0.382f, 0.618f)
                    for (r in ratios) {
                        val x = cropRect.left + cropRect.width * r
                        val y = cropRect.top + cropRect.height * r
                        drawLine(gridColor, Offset(x, cropRect.top), Offset(x, cropRect.bottom), 1f)
                        drawLine(gridColor, Offset(cropRect.left, y), Offset(cropRect.right, y), 1f)
                    }
                }
                GridMode.CROSSHAIR -> {
                    val cx = cropRect.center.x
                    val cy = cropRect.center.y
                    val arm = 18.dp.toPx()
                    drawLine(gridColor, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.4.dp.toPx())
                    drawLine(gridColor, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.4.dp.toPx())
                }
                GridMode.OFF -> Unit
            }

            // Tap-to-focus reticle
            if (focusPointNorm != null) {
                val fx = focusPointNorm.x * w
                val fy = focusPointNorm.y * h
                val half = 24.dp.toPx()
                val seg = 9.dp.toPx()
                val fc = ViColors.SignalOrange
                val fsw = 2.dp.toPx()
                drawLine(fc, Offset(fx - half, fy - half), Offset(fx - half + seg, fy - half), fsw)
                drawLine(fc, Offset(fx - half, fy - half), Offset(fx - half, fy - half + seg), fsw)
                drawLine(fc, Offset(fx + half, fy - half), Offset(fx + half - seg, fy - half), fsw)
                drawLine(fc, Offset(fx + half, fy - half), Offset(fx + half, fy - half + seg), fsw)
                drawLine(fc, Offset(fx - half, fy + half), Offset(fx - half + seg, fy + half), fsw)
                drawLine(fc, Offset(fx - half, fy + half), Offset(fx - half, fy + half - seg), fsw)
                drawLine(fc, Offset(fx + half, fy + half), Offset(fx + half - seg, fy + half), fsw)
                drawLine(fc, Offset(fx + half, fy + half), Offset(fx + half, fy + half - seg), fsw)
                drawCircle(fc, 2.5.dp.toPx(), Offset(fx, fy))
            }
        }

        // Top embedded LCD telemetry strip
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xAA0B0C0E))
                    .border(0.8.dp, ViColors.BevelHighlight.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (hasLut) ViColors.SkyLut else ViColors.SignalOrange)
                )
                Text(
                    text = if (hasLut) "LUT · $presetName" else "BURN-IN · $presetName",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.8.sp,
                    color = ViColors.CeramicWhite
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xAA0B0C0E))
                    .border(0.8.dp, ViColors.BevelHighlight.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = String.format("EV %+.1f", evBias),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = if (kotlin.math.abs(evBias) > 0.05f) ViColors.AmberLed else ViColors.AluminumMuted
                )
                Text(
                    text = String.format("%.1f×", zoomRatio),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = ViColors.CeramicWhite
                )
                Text(
                    text = aspectRatio.label,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = ViColors.AluminumMuted
                )
            }
        }

        // Interactive live split-compare handle
        if (splitCompareEnabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SplitBadge("RAW")
                SplitBadge(presetName)
            }

            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val xPx = (splitPosition * widthPx).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(xPx - 22, 0) }
                        .width(44.dp)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { _, drag ->
                                onSplitPositionChange((splitPosition + drag / widthPx).coerceIn(0.08f, 0.92f))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(ViColors.SignalOrange)
                            .border(2.dp, ViColors.CeramicWhite, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "↔",
                            color = ViColors.CeramicWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        // Real-time matte OLED RGB + Luma histogram & light metering advisory
        if (histogramEnabled && telemetry != null) {
            LiveHistogramOverlay(
                telemetry = telemetry,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = if (splitCompareEnabled) 44.dp else 10.dp)
            )
        }

        // Big self-timer countdown numeral
        AnimatedVisibility(
            visible = countdownSeconds > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Text(
                text = "$countdownSeconds",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 92.sp,
                color = ViColors.CeramicWhite.copy(alpha = 0.9f)
            )
        }

        // Mechanical shutter flash pulse
        if (pulseAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = pulseAlpha))
            )
        }
    }
}

@Composable
private fun LiveHistogramOverlay(
    telemetry: LightMeterTelemetry,
    modifier: Modifier = Modifier
) {
    val advisoryColor = when {
        telemetry.advisory.startsWith("CLIPPING") -> ViColors.DangerRed
        telemetry.advisory == "BALANCED" -> ViColors.ReadySage
        else -> ViColors.AmberLed
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xD80B0C0E))
            .border(0.8.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(148.dp)
                .height(46.dp)
        ) {
            val w = size.width
            val h = size.height
            // Subtle quarter-stop grid lines
            val grid = Color.White.copy(alpha = 0.12f)
            for (i in 1..3) {
                val x = w * i / 4f
                drawLine(grid, Offset(x, 0f), Offset(x, h), 1f)
            }
            drawLine(grid, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1f)

            val n = telemetry.lumaBins.size
            if (n >= 2) {
                val stepX = w / (n - 1).toFloat()
                val lumaFill = Path().apply {
                    moveTo(0f, h)
                    for (i in 0 until n) {
                        lineTo(i * stepX, h - telemetry.lumaBins[i].coerceIn(0f, 1f) * (h - 2f))
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(lumaFill, color = Color.White.copy(alpha = 0.22f))

                fun strokeBins(bins: FloatArray, color: Color, strokePx: Float) {
                    val path = Path().apply {
                        for (i in bins.indices) {
                            val x = i * stepX
                            val y = h - bins[i].coerceIn(0f, 1f) * (h - 2f)
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }
                    drawPath(path, color = color, style = Stroke(width = strokePx))
                }

                strokeBins(telemetry.redBins, Color(0xCCFF5252), 1.3.dp.toPx())
                strokeBins(telemetry.greenBins, Color(0xCC5CD67A), 1.3.dp.toPx())
                strokeBins(telemetry.blueBins, Color(0xCC4DA6FF), 1.3.dp.toPx())
                strokeBins(telemetry.lumaBins, Color.White.copy(alpha = 0.85f), 1.1.dp.toPx())
            }
        }
        Row(
            modifier = Modifier.width(148.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "%dK · %.1fEV · C%.0f%%",
                    telemetry.estimatedKelvin,
                    telemetry.dynamicRangeStops,
                    telemetry.highlightClipPercent
                ),
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
                color = ViColors.CeramicWhite
            )
        }
        Text(
            text = telemetry.advisory,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 7.5.sp,
            color = advisoryColor,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(advisoryColor.copy(alpha = 0.14f))
                .border(0.6.dp, advisoryColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SplitBadge(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        letterSpacing = 0.9.sp,
        color = ViColors.CeramicWhite,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xCC0B0C0E))
            .border(0.8.dp, ViColors.SignalOrange.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    )
}

private fun computeAspectRect(width: Float, height: Float, targetAspect: Float): Rect {
    val containerAspect = width / height.coerceAtLeast(1f)
    return if (targetAspect > containerAspect) {
        val rectH = width / targetAspect
        val top = (height - rectH) * 0.5f
        Rect(0f, top, width, top + rectH)
    } else {
        val rectW = height * targetAspect
        val left = (width - rectW) * 0.5f
        Rect(left, 0f, left + rectW, height)
    }
}
