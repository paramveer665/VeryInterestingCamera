package com.veryinterestingcam.app.color

import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.ColorGradeParams
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin CPU burn-in processor used for:
 * - Instant preview thumbnails in Taste Matcher & Preset Lab
 * - Safe automatic fallback if headless EGL14/GLES30 fails on a quirky GPU driver
 * - Deterministic JVM unit testing of the full burn-in pipeline
 */
object CpuBurnInProcessor {

    fun process(
        source: RgbImage,
        grade: ColorGradeParams,
        lut3D: Lut3D? = null,
        aspectRatio: AspectRatioMode? = null,
        grainSeed: Float = 17.3f,
        highlightProtect: Boolean = false
    ): RgbImage {
        val cropped = if (aspectRatio != null) {
            source.centerCropToAspect(aspectRatio.targetAspectFor(source.width, source.height))
        } else {
            source
        }

        val w = cropped.width
        val h = cropped.height
        val g = grade.normalized()
        val out = FloatArray(w * h * 3)
        val tmp = FloatArray(3)
        val lutOut = FloatArray(3)
        val useLut = lut3D != null && g.lutStrength > 0.001f

        val halfW = max(1f, w * 0.5f)
        val halfH = max(1f, h * 0.5f)

        var ptr = 0
        for (y in 0 until h) {
            val v = (y + 0.5f) / h
            val ny = (y + 0.5f - halfH) / halfH
            for (x in 0 until w) {
                val u = (x + 0.5f) / w
                val nx = (x + 0.5f - halfW) / halfW

                var r = cropped.rgb[ptr]
                var gr = cropped.rgb[ptr + 1]
                var b = cropped.rgb[ptr + 2]

                // Apply parametric grade first (or lightly alongside LUT when user tunes knobs)
                Lut3DGenerator.applyColorGradePixel(r, gr, b, g, tmp, highlightProtect = highlightProtect)
                r = tmp[0]
                gr = tmp[1]
                b = tmp[2]

                // Blend 3D LUT when attached
                if (useLut && lut3D != null) {
                    lut3D.sampleTrilinear(r, gr, b, lutOut)
                    val s = g.lutStrength
                    r = ColorSpaces.lerp(r, lutOut[0], s)
                    gr = ColorSpaces.lerp(gr, lutOut[1], s)
                    b = ColorSpaces.lerp(b, lutOut[2], s)
                }

                // Organic luma-weighted film grain
                if (g.grainAmount > 0.005f) {
                    val lum = ColorSpaces.luma709(r, gr, b)
                    val midWeight = 1f - abs(lum - 0.5f) * 1.15f
                    val gx = floor(u * w / g.grainSize)
                    val gy = floor(v * h / g.grainSize)
                    val n1 = hashNoise(gx, gy, grainSeed) - 0.5f
                    val n2 = hashNoise(gx + 13.7f, gy + 29.3f, grainSeed * 1.37f) - 0.5f
                    val delta = (n1 * 0.7f + n2 * 0.3f) * g.grainAmount * 0.22f * midWeight.coerceAtLeast(0.25f)
                    r += delta
                    gr += delta
                    b += delta
                }

                // Optical radial vignette
                if (g.vignette > 0.005f) {
                    val dist = hypot(nx, ny) / 1.4142135f
                    val vig = ColorSpaces.smoothstep(0.32f, 1.05f, dist)
                    val mult = 1f - vig * g.vignette * 0.62f
                    r *= mult
                    gr *= mult
                    b *= mult
                }

                // 1-LSB triangular-PDF (TPDF) anti-banding dither before 8-bit quantization
                val d1 = hashNoise(x.toFloat(), y.toFloat(), grainSeed)
                val d2 = hashNoise(x + 17.1f, y + 31.7f, grainSeed + 1.9f)
                val tpdf = (d1 - d2) / 255f
                out[ptr] = (r + tpdf).coerceIn(0f, 1f)
                out[ptr + 1] = (gr + tpdf).coerceIn(0f, 1f)
                out[ptr + 2] = (b + tpdf).coerceIn(0f, 1f)
                ptr += 3
            }
        }
        return RgbImage(w, h, out)
    }

    private fun hashNoise(x: Float, y: Float, seed: Float): Float {
        val dot = x * 12.9898f + y * 78.233f + seed * 37.719f
        val s = sin(dot.toDouble()) * 43758.5453
        return (s - floor(s)).toFloat()
    }

    /**
     * Generates a rich synthetic color-checker + gradient calibration scene for instant previews
     * inside Preset Lab and Taste Matcher before the user picks a custom test photo.
     */
    fun generateCalibrationScene(width: Int = 360, height: Int = 270): RgbImage {
        val swatchHex = longArrayOf(
            0xFF735244, 0xFFC29682, 0xFF627A9D, 0xFF576C43, 0xFF8580B1, 0xFF67BDAA,
            0xFFD67E2C, 0xFF505BA6, 0xFFC15A63, 0xFF5E3C6C, 0xFF9DBC40, 0xFFE0A32E,
            0xFF383D96, 0xFF469449, 0xFFAF363C, 0xFFE7C71F, 0xFFBB5695, 0xFF0885A1
        )
        return RgbImage.fromGenerator(width, height) { x, y, out ->
            val u = x.toFloat() / (width - 1)
            val v = y.toFloat() / (height - 1)

            when {
                // Top sky + golden horizon gradient with bright sun orb for halation preview
                v < 0.42f -> {
                    val t = v / 0.42f
                    var r = ColorSpaces.lerp(0.18f, 0.94f, t)
                    var g = ColorSpaces.lerp(0.36f, 0.72f, t)
                    var b = ColorSpaces.lerp(0.66f, 0.50f, t)
                    val sunDist = hypot(u - 0.72f, (v - 0.24f) * 1.3f)
                    if (sunDist < 0.14f) {
                        val glow = (1f - sunDist / 0.14f)
                        r = ColorSpaces.lerp(r, 1.0f, glow * glow)
                        g = ColorSpaces.lerp(g, 0.98f, glow * glow)
                        b = ColorSpaces.lerp(b, 0.90f, glow * glow)
                    }
                    out[0] = r; out[1] = g; out[2] = b
                }
                // Middle 6x3 Macbeth-inspired color checker patches
                v < 0.84f -> {
                    val col = ((u * 6f).toInt()).coerceIn(0, 5)
                    val row = (((v - 0.42f) / 0.42f) * 3f).toInt().coerceIn(0, 2)
                    val fx = (u * 6f) - col
                    val fy = ((v - 0.42f) / 0.42f) * 3f - row
                    if (fx < 0.05f || fx > 0.95f || fy < 0.06f || fy > 0.94f) {
                        out[0] = 0.08f; out[1] = 0.08f; out[2] = 0.09f
                    } else {
                        val hex = swatchHex[row * 6 + col]
                        out[0] = ((hex shr 16) and 0xFF) / 255f
                        out[1] = ((hex shr 8) and 0xFF) / 255f
                        out[2] = (hex and 0xFF) / 255f
                    }
                }
                // Bottom grayscale step wedge
                else -> {
                    val step = ((u * 10f).toInt()).coerceIn(0, 9) / 9f
                    out[0] = step; out[1] = step; out[2] = step
                }
            }
        }
    }
}
