package com.veryinterestingcam.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.ui.theme.ViColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Machined horizontal knurled thumbwheel dial.
 * Produces tactile detent tick callbacks as the user scrubs across notches.
 */
@Composable
fun KnurledDialWheel(
    valueNormalized: Float,
    stepCount: Int,
    onStepDelta: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = ViColors.SignalOrange,
    labelLeft: String = "",
    labelCenter: String = "",
    labelRight: String = "",
    pxPerDetent: Float = 34f
) {
    val view = LocalView.current
    val currentOnStepDelta by rememberUpdatedState(onStepDelta)
    var scrollOffset by remember { mutableFloatStateOf(0f) }
    var accumulatedPx by remember { mutableFloatStateOf(0f) }
    val detentPx = pxPerDetent.coerceIn(18f, 64f)

    Column(modifier = modifier.fillMaxWidth()) {
        if (labelLeft.isNotEmpty() || labelCenter.isNotEmpty() || labelRight.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = labelLeft,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    color = ViColors.AluminumDim
                )
                Text(
                    text = labelCenter,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = ViColors.CeramicWhite
                )
                Text(
                    text = labelRight,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    color = ViColors.AluminumDim
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ViColors.InsetWell)
                .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .pointerInput(stepCount) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        scrollOffset += dragAmount
                        accumulatedPx += dragAmount
                        val steps = (accumulatedPx / detentPx).toInt()
                        if (steps != 0) {
                            accumulatedPx -= steps * detentPx
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            // Dragging left moves to next item (+), dragging right moves to prev (-)
                            currentOnStepDelta(-steps)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midX = w * 0.5f

                // Cylindrical anodized barrel sheen
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF0A0B0D),
                            Color(0xFF23262B),
                            Color(0xFF31353D),
                            Color(0xFF23262B),
                            Color(0xFF0A0B0D)
                        )
                    )
                )

                // Top/bottom rim shadow for recessed machined pocket
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent),
                        startY = 0f,
                        endY = h * 0.28f
                    )
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                        startY = h * 0.72f,
                        endY = h
                    )
                )

                // Machined vertical knurling grooves
                val grooveSpacing = 12f
                val phase = ((scrollOffset % grooveSpacing) + grooveSpacing) % grooveSpacing
                var gx = phase - grooveSpacing
                while (gx < w + grooveSpacing) {
                    val norm = ((gx - midX) / midX).coerceIn(-1f, 1f)
                    val falloff = cos(norm * Math.PI.toFloat() * 0.5f).coerceAtLeast(0.08f)
                    // Shadow cut
                    drawLine(
                        color = Color.Black.copy(alpha = 0.58f * falloff),
                        start = Offset(gx, 4f),
                        end = Offset(gx, h - 4f),
                        strokeWidth = 2.0f
                    )
                    // Machined highlight ridge
                    drawLine(
                        color = Color(0xFF8C929E).copy(alpha = 0.26f * falloff),
                        start = Offset(gx + 2.2f, 5f),
                        end = Offset(gx + 2.2f, h - 5f),
                        strokeWidth = 1.1f
                    )
                    gx += grooveSpacing
                }

                // Bottom calibrated value track showing normalized dial position
                val trackMargin = 18f
                val trackW = w - trackMargin * 2f
                drawLine(
                    color = ViColors.BevelHighlight.copy(alpha = 0.5f),
                    start = Offset(trackMargin, h - 6f),
                    end = Offset(trackMargin + trackW, h - 6f),
                    strokeWidth = 2f
                )
                val markerX = trackMargin + trackW * valueNormalized.coerceIn(0f, 1f)
                drawCircle(
                    color = accentColor,
                    radius = 3.2f,
                    center = Offset(markerX, h - 6f)
                )

                // Fixed signal-orange center index notch
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(midX - 2.2f, 2f),
                    size = Size(4.4f, 16f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }
    }
}

/**
 * Heavy machined two-stage tactile shutter button with ceramic/orange cap and burn-in progress ring.
 */
@Composable
fun TactileShutterButton(
    isBurning: Boolean,
    countdownSeconds: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 78.dp,
    accentColor: Color = ViColors.SignalOrange
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.55f),
        label = "shutterScale"
    )

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF3E424B), Color(0xFF1A1C20))
                )
            )
            .border(1.5.dp, ViColors.BevelHighlight, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = !isBurning,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Inner dark collar well
        Box(
            modifier = Modifier
                .size(size - 10.dp)
                .clip(CircleShape)
                .background(ViColors.InsetWell)
                .border(1.dp, Color.Black, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isBurning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(size - 14.dp),
                    color = accentColor,
                    strokeWidth = 3.dp
                )
            }

            // Ceramic & signal-orange shutter cap
            Box(
                modifier = Modifier
                    .size(size - 20.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = if (pressed) {
                                listOf(ViColors.SignalOrangeDark, accentColor)
                            } else {
                                listOf(accentColor.copy(alpha = 0.98f), ViColors.SignalOrangeDark)
                            }
                        )
                    )
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.28f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (countdownSeconds > 0) {
                    Text(
                        text = "$countdownSeconds",
                        color = ViColors.CeramicWhite,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    )
                }
            }
        }
    }
}

/**
 * Beveled physical hardware keycap with illuminated LED status dot.
 */
@Composable
fun PhysicalToggleButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    ledColor: Color = ViColors.SignalOrange,
    compact: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "keyScale"
    )
    val shape = RoundedCornerShape(9.dp)

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = if (active || pressed) {
                        listOf(Color(0xFF1A1C20), Color(0xFF25282F))
                    } else {
                        listOf(Color(0xFF32363E), Color(0xFF22252A))
                    }
                )
            )
            .border(
                width = 1.dp,
                color = if (active) ledColor.copy(alpha = 0.65f) else ViColors.BevelHighlight,
                shape = shape
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(
                horizontal = if (compact) 8.dp else 11.dp,
                vertical = if (compact) 6.dp else 8.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (active) ledColor else ViColors.AluminumDim.copy(alpha = 0.45f))
            )
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
            if (label.isNotEmpty()) {
                Text(
                    text = label,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = if (compact) 9.sp else 10.sp,
                    letterSpacing = 0.8.sp,
                    color = if (active) ViColors.CeramicWhite else ViColors.AluminumMuted
                )
            }
        }
    }
}

/**
 * Tactile horizontal hardware fader slider with monospace readout and zero-point tick.
 */
@Composable
fun HardwareSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    formatValue: (Float) -> String = { v ->
        if (abs(v) < 0.005f) "0" else String.format("%+.2f", v)
    },
    accentColor: Color = ViColors.SignalOrange,
    onTick: (() -> Unit)? = null
) {
    val view = LocalView.current
    var lastDetent by remember { mutableFloatStateOf(value) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
                color = ViColors.AluminumMuted
            )
            Text(
                text = formatValue(value),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ViColors.CeramicWhite
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = { next ->
                val span = valueRange.endInclusive - valueRange.start
                if (onTick != null && span > 0f && abs(next - lastDetent) / span >= 0.06f) {
                    lastDetent = next
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onTick()
                }
                onValueChange(next)
            },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = ViColors.CeramicWhite,
                activeTrackColor = accentColor,
                inactiveTrackColor = ViColors.InsetWell
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

/**
 * Oscilloscope-style tone curve display with lifted-black indicator & identity diagonal.
 */
@Composable
fun ToneCurvePreviewCanvas(
    samples: List<Float>,
    modifier: Modifier = Modifier,
    accentColor: Color = ViColors.SignalOrange
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ViColors.InsetWell)
            .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Grid rules (quarters)
            for (i in 1..3) {
                val fx = w * i / 4f
                val fy = h * i / 4f
                drawLine(ViColors.BevelHighlight.copy(alpha = 0.25f), Offset(fx, 0f), Offset(fx, h), 1f)
                drawLine(ViColors.BevelHighlight.copy(alpha = 0.25f), Offset(0f, fy), Offset(w, fy), 1f)
            }

            // Linear identity diagonal
            drawLine(
                color = ViColors.AluminumDim.copy(alpha = 0.45f),
                start = Offset(0f, h),
                end = Offset(w, 0f),
                strokeWidth = 1.5f
            )

            if (samples.size >= 2) {
                val path = Path()
                samples.forEachIndexed { idx, yVal ->
                    val px = (idx.toFloat() / (samples.size - 1)) * w
                    val py = (1f - yVal.coerceIn(0f, 1f)) * h
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(
                    path = path,
                    color = accentColor.copy(alpha = 0.26f),
                    style = Stroke(width = 7f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = path,
                    color = accentColor,
                    style = Stroke(width = 2.6f, cap = StrokeCap.Round)
                )
                // Black-floor dot
                val bY = (1f - samples.first().coerceIn(0f, 1f)) * h
                drawCircle(color = ViColors.CeramicWhite, radius = 3.5f, center = Offset(0f, bY))
                // White-point dot
                val wY = (1f - samples.last().coerceIn(0f, 1f)) * h
                drawCircle(color = ViColors.CeramicWhite, radius = 3.5f, center = Offset(w, wY))
            }
        }
    }
}

/**
 * Row of circular machined color wells displaying a preset's extracted 5-swatch palette.
 */
@Composable
fun ColorSwatchStrip(
    paletteHex: List<Long>,
    modifier: Modifier = Modifier,
    swatchSize: Dp = 20.dp
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        paletteHex.take(5).forEach { hex ->
            Box(
                modifier = Modifier
                    .size(swatchSize)
                    .clip(CircleShape)
                    .background(Color(hex or 0xFF000000L))
                    .border(1.2.dp, ViColors.BevelHighlight, CircleShape)
            )
        }
    }
}

/**
 * Machined telemetry chip card (e.g., PSNR, ΔE, Gamut Coverage, Consistency).
 */
@Composable
fun TelemetryStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: Color = ViColors.ReadySage
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ViColors.InsetWell)
            .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            color = ViColors.AluminumDim
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            color = accentColor
        )
    }
}
