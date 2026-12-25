package com.veryinterestingcam.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Tactile industrial hardware palette inspired by Braun and matte-black rangefinders.
 */
object ViColors {
    val ChassisGraphite = Color(0xFF141517)
    val DeckAnodized = Color(0xFF1E2024)
    val MachinedCap = Color(0xFF2A2D33)
    val MachinedCapPressed = Color(0xFF202227)
    val BevelHighlight = Color(0xFF3C4049)
    val BevelShadow = Color(0xFF0A0B0D)
    val InsetWell = Color(0xFF0B0C0E)
    val CeramicWhite = Color(0xFFEDEAE2)
    val SignalOrange = Color(0xFFFF5420)
    val SignalOrangeDark = Color(0xFFC83A10)
    val AmberLed = Color(0xFFFFB020)
    val ReadySage = Color(0xFF4ADE80)
    val SkyLut = Color(0xFF38BDF8)
    val AluminumMuted = Color(0xFF8E939E)
    val AluminumDim = Color(0xFF5D626D)
    val DangerRed = Color(0xFFEF4444)
}

private val ViColorScheme = darkColorScheme(
    primary = ViColors.SignalOrange,
    onPrimary = ViColors.CeramicWhite,
    secondary = ViColors.AmberLed,
    onSecondary = ViColors.InsetWell,
    background = ViColors.ChassisGraphite,
    onBackground = ViColors.CeramicWhite,
    surface = ViColors.DeckAnodized,
    onSurface = ViColors.CeramicWhite,
    surfaceVariant = ViColors.MachinedCap,
    onSurfaceVariant = ViColors.AluminumMuted,
    outline = ViColors.BevelHighlight,
    error = ViColors.DangerRed
)

private val ViTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 20.sp,
        letterSpacing = 1.6.sp,
        color = ViColors.CeramicWhite
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        letterSpacing = 1.2.sp,
        color = ViColors.CeramicWhite
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.0.sp,
        color = ViColors.AluminumMuted
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 9.5.sp,
        letterSpacing = 0.9.sp,
        color = ViColors.AluminumDim
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ViColors.CeramicWhite
    )
)

@Composable
fun VeryInterestingCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ViColorScheme,
        typography = ViTypography,
        content = content
    )
}
