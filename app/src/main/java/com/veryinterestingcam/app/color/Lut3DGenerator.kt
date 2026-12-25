package com.veryinterestingcam.app.color

import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.HslBandAdjustment
import kotlin.math.max
import kotlin.math.pow

/**
 * Exact CPU mirror of the OpenGL ES 3.0 grading pipeline (without spatial effects like grain/halation).
 * Guarantees LUT export and CPU fallback match live GPU rendering.
 */
object Lut3DGenerator {

    private val bandHalfWidths = floatArrayOf(34f, 30f, 38f, 52f, 46f, 46f, 44f, 38f)

    fun applyColorGradePixel(
        rIn: Float,
        gIn: Float,
        bIn: Float,
        grade: ColorGradeParams,
        outRgb: FloatArray,
        highlightProtect: Boolean = false
    ) {
        val g = grade.normalized()
        var r = rIn.coerceIn(0f, 1f)
        var gr = gIn.coerceIn(0f, 1f)
        var b = bIn.coerceIn(0f, 1f)

        // 1–2. Extended linear-light exposure, HL-Safe recovery, white balance & filmic roll-off
        val effRolloff = if (highlightProtect) max(g.highlightRolloff, 0.65f) else g.highlightRolloff
        if (g.exposureEv != 0f || highlightProtect || g.temperature != 0f || g.tint != 0f || effRolloff > 0.01f) {
            val evMult = 2f.pow(g.exposureEv)
            var lr = ColorSpaces.srgbToLinear(r) * evMult
            var lg = ColorSpaces.srgbToLinear(gr) * evMult
            var lb = ColorSpaces.srgbToLinear(b) * evMult
            if (highlightProtect) {
                val lumaLin = ColorSpaces.luma709(lr, lg, lb)
                val liftMask = 1f - ColorSpaces.smoothstep(0.18f, 0.72f, lumaLin)
                val liftGain = ColorSpaces.lerp(1f, 1.28f, liftMask)
                lr *= liftGain
                lg *= liftGain
                lb *= liftGain
            }
            if (g.temperature != 0f || g.tint != 0f) {
                ColorSpaces.applyLinearWhiteBalance(lr, lg, lb, g.temperature, g.tint, outRgb)
                lr = outRgb[0]
                lg = outRgb[1]
                lb = outRgb[2]
            }
            ColorSpaces.applyHighlightRolloff(lr, lg, lb, effRolloff, outRgb)
            r = ColorSpaces.linearToSrgb(outRgb[0])
            gr = ColorSpaces.linearToSrgb(outRgb[1])
            b = ColorSpaces.linearToSrgb(outRgb[2])
        }

        // 3. Parametric tone curve + matte fade
        r = ToneCurveEvaluator.evaluateParametricTone(r, g)
        gr = ToneCurveEvaluator.evaluateParametricTone(gr, g)
        b = ToneCurveEvaluator.evaluateParametricTone(b, g)

        // 4. 8-band selective HSL adjustments with skin-tone protection guard
        val skinGuard = if (g.skinProtection > 0.001f && !g.monochrome) {
            1f - computeSkinMask(r, gr, b) * g.skinProtection * 0.72f
        } else {
            1f
        }
        val hasHsl = g.hslBands.any { it.hueShiftDeg != 0f || it.saturation != 0f || it.luminance != 0f }
        if (hasHsl && !g.monochrome) {
            val hsl = FloatArray(3)
            ColorSpaces.rgbToHsl(r, gr, b, hsl)
            if (hsl[1] > 0.04f) {
                var dh = 0f
                var ds = 0f
                var dl = 0f
                var totalW = 0f
                val centers = HslBandAdjustment.BAND_CENTERS_DEG
                for (i in 0 until HslBandAdjustment.BAND_COUNT) {
                    val adj = g.hslBands[i]
                    if (adj.hueShiftDeg == 0f && adj.saturation == 0f && adj.luminance == 0f) continue
                    val w = ColorSpaces.cosWeightDeg(hsl[0], centers[i], bandHalfWidths[i])
                    if (w > 0f) {
                        dh += adj.hueShiftDeg * w
                        ds += adj.saturation * w
                        dl += adj.luminance * w
                        totalW += w
                    }
                }
                if (totalW > 0f) {
                    val strength = ColorSpaces.smoothstep(0.04f, 0.22f, hsl[1]) * skinGuard
                    val newH = ((hsl[0] + dh * strength) % 360f + 360f) % 360f
                    val newS = (hsl[1] * (1f + ds * strength * 0.85f)).coerceIn(0f, 1f)
                    val newL = (hsl[2] + dl * strength * 0.22f).coerceIn(0f, 1f)
                    ColorSpaces.hslToRgb(newH, newS, newL, outRgb)
                    r = outRgb[0]
                    gr = outRgb[1]
                    b = outRgb[2]
                }
            }
        }

        // 5. Vibrance, Saturation & Monochrome
        val lum = ColorSpaces.luma709(r, gr, b)
        if (g.monochrome) {
            val monoLum = ColorSpaces.luma709(r, gr, b)
            // Classic silver film channel emphasis
            val silver = (0.28f * r + 0.58f * gr + 0.14f * b).coerceIn(0f, 1f)
            val m = ColorSpaces.lerp(monoLum, silver, 0.55f)
            r = m
            gr = m
            b = m
        } else {
            val maxC = max(r, max(gr, b))
            val minC = minOf(r, gr, b)
            val satNow = maxC - minC
            val vibScale = g.vibrance * (1f - satNow) * 0.85f
            val rawSatFactor = (1f + g.saturation + vibScale).coerceIn(0f, 2.2f)
            val satFactor = (1f + (rawSatFactor - 1f) * skinGuard).coerceIn(0f, 2.2f)
            r = (lum + (r - lum) * satFactor).coerceIn(0f, 1f)
            gr = (lum + (gr - lum) * satFactor).coerceIn(0f, 1f)
            b = (lum + (b - lum) * satFactor).coerceIn(0f, 1f)
        }

        // 6. Split toning (Shadows & Highlights)
        val st = g.splitTone
        if (st.shadowStrength > 0f || st.highlightStrength > 0f) {
            val pivot = (0.5f + st.balance * 0.25f).coerceIn(0.2f, 0.8f)
            val lumAfter = ColorSpaces.luma709(r, gr, b)
            val shW = (1f - ColorSpaces.smoothstep(0.02f, pivot + 0.15f, lumAfter)) * st.shadowStrength * 0.42f
            val hiW = ColorSpaces.smoothstep(pivot - 0.15f, 0.96f, lumAfter) * st.highlightStrength * 0.42f
            val tint = FloatArray(3)
            if (shW > 0f) {
                ColorSpaces.hueToRgbUnit(st.shadowHueDeg, tint)
                r += tint[0] * shW
                gr += tint[1] * shW
                b += tint[2] * shW
            }
            if (hiW > 0f) {
                ColorSpaces.hueToRgbUnit(st.highlightHueDeg, tint)
                r += tint[0] * hiW
                gr += tint[1] * hiW
                b += tint[2] * hiW
            }
        }

        outRgb[0] = r.coerceIn(0f, 1f)
        outRgb[1] = gr.coerceIn(0f, 1f)
        outRgb[2] = b.coerceIn(0f, 1f)
    }

    fun generateFromGrade(grade: ColorGradeParams, size: Int = 17, title: String = "Preset LUT"): Lut3D {
        val data = FloatArray(size * size * size * 3)
        val denom = max(1, size - 1).toFloat()
        val out = FloatArray(3)
        var ptr = 0
        for (bi in 0 until size) {
            val b = bi / denom
            for (gi in 0 until size) {
                val g = gi / denom
                for (ri in 0 until size) {
                    val r = ri / denom
                    applyColorGradePixel(r, g, b, grade, out)
                    data[ptr++] = out[0]
                    data[ptr++] = out[1]
                    data[ptr++] = out[2]
                }
            }
        }
        return Lut3D(size, data, title)
    }

    /**
     * Smooth elliptical skin-tone mask centered at 26 deg HSL hue
     * (hue ~8..46 deg, saturation ~0.12..0.72, lightness ~0.20..0.88).
     */
    internal fun computeSkinMask(r: Float, g: Float, b: Float): Float {
        val hsl = FloatArray(3)
        ColorSpaces.rgbToHsl(r, g, b, hsl)
        val hueDist = kotlin.math.abs(ColorSpaces.hueDiffDeg(hsl[0], 26f))
        val hueW = 1f - ColorSpaces.smoothstep(8f, 20f, hueDist)
        val satIn = ColorSpaces.smoothstep(0.08f, 0.20f, hsl[1]) *
            (1f - ColorSpaces.smoothstep(0.60f, 0.78f, hsl[1]))
        val lumIn = ColorSpaces.smoothstep(0.16f, 0.30f, hsl[2]) *
            (1f - ColorSpaces.smoothstep(0.76f, 0.92f, hsl[2]))
        return (hueW * satIn * lumIn).coerceIn(0f, 1f)
    }
}
