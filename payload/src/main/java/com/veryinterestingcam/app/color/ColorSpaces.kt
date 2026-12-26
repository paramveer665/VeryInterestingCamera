package com.veryinterestingcam.app.color

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin color space transforms: sRGB <-> Linear, OKLab, HSL, white balance, and Rec.709 luma.
 */
object ColorSpaces {

    fun srgbToLinear(c: Float): Float {
        val x = c.coerceIn(0f, 1f)
        return if (x <= 0.04045f) x / 12.92f else ((x + 0.055f) / 1.055f).pow(2.4f)
    }

    fun linearToSrgb(c: Float): Float {
        val x = c.coerceIn(0f, 1f)
        return if (x <= 0.0031308f) x * 12.92f else 1.055f * x.pow(1f / 2.4f) - 0.055f
    }

    fun luma709(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b

    /**
     * Björn Ottosson's OKLab transform from linear sRGB.
     */
    fun linearRgbToOklab(r: Float, g: Float, b: Float, outLab: FloatArray) {
        val l = 0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b
        val m = 0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b
        val s = 0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b

        val l_ = cbrt(max(l, 0f).toDouble()).toFloat()
        val m_ = cbrt(max(m, 0f).toDouble()).toFloat()
        val s_ = cbrt(max(s, 0f).toDouble()).toFloat()

        outLab[0] = 0.2104542553f * l_ + 0.7936177850f * m_ - 0.0040720468f * s_
        outLab[1] = 1.9779984951f * l_ - 2.4285922050f * m_ + 0.4505937099f * s_
        outLab[2] = 0.0259040371f * l_ + 0.7827717662f * m_ - 0.8086757660f * s_
    }

    fun oklabToLinearRgb(L: Float, a: Float, b: Float, outRgb: FloatArray) {
        val l_ = L + 0.3963377774f * a + 0.2158037573f * b
        val m_ = L - 0.1055613458f * a - 0.0638541728f * b
        val s_ = L - 0.0894841775f * a - 1.2914855480f * b

        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_

        outRgb[0] = +4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s
        outRgb[1] = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s
        outRgb[2] = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
    }

    fun srgbToOklab(r: Float, g: Float, b: Float, outLab: FloatArray) {
        linearRgbToOklab(srgbToLinear(r), srgbToLinear(g), srgbToLinear(b), outLab)
    }

    fun oklabToSrgb(L: Float, a: Float, b: Float, outRgb: FloatArray) {
        oklabToLinearRgb(L, a, b, outRgb)
        outRgb[0] = linearToSrgb(outRgb[0].coerceIn(0f, 1f))
        outRgb[1] = linearToSrgb(outRgb[1].coerceIn(0f, 1f))
        outRgb[2] = linearToSrgb(outRgb[2].coerceIn(0f, 1f))
    }

    fun oklabDeltaE(l1: Float, a1: Float, b1: Float, l2: Float, a2: Float, b2: Float): Float {
        val dl = l1 - l2
        val da = a1 - a2
        val db = b1 - b2
        return sqrt(dl * dl + da * da + db * db) * 100f
    }

    /**
     * Converts sRGB [0,1] into HSL where H is [0, 360), S is [0, 1], L is [0, 1].
     */
    fun rgbToHsl(r: Float, g: Float, b: Float, outHsl: FloatArray) {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val d = maxC - minC
        val l = (maxC + minC) * 0.5f

        val h: Float
        val s: Float
        if (d < 1e-5f) {
            h = 0f
            s = 0f
        } else {
            s = if (l > 0.5f) d / max(2f - maxC - minC, 1e-5f) else d / max(maxC + minC, 1e-5f)
            h = when {
                maxC == r -> {
                    var hv = (g - b) / d
                    if (g < b) hv += 6f
                    hv * 60f
                }
                maxC == g -> ((b - r) / d + 2f) * 60f
                else -> ((r - g) / d + 4f) * 60f
            }
        }
        outHsl[0] = ((h % 360f) + 360f) % 360f
        outHsl[1] = s.coerceIn(0f, 1f)
        outHsl[2] = l.coerceIn(0f, 1f)
    }

    fun hslToRgb(hDeg: Float, s: Float, l: Float, outRgb: FloatArray) {
        val sat = s.coerceIn(0f, 1f)
        val lum = l.coerceIn(0f, 1f)
        if (sat < 1e-5f) {
            outRgb[0] = lum
            outRgb[1] = lum
            outRgb[2] = lum
            return
        }
        val q = if (lum < 0.5f) lum * (1f + sat) else lum + sat - lum * sat
        val p = 2f * lum - q
        val hNorm = (((hDeg % 360f) + 360f) % 360f) / 360f

        outRgb[0] = hue2Rgb(p, q, hNorm + 1f / 3f)
        outRgb[1] = hue2Rgb(p, q, hNorm)
        outRgb[2] = hue2Rgb(p, q, hNorm - 1f / 3f)
    }

    private fun hue2Rgb(p: Float, q: Float, tIn: Float): Float {
        var t = tIn
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }

    /**
     * Shortest signed angular difference a - b in degrees within [-180, 180].
     */
    fun hueDiffDeg(aDeg: Float, bDeg: Float): Float {
        var d = (aDeg - bDeg) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    fun angleFromOklabAbDeg(a: Float, b: Float): Float {
        val deg = (atan2(b.toDouble(), a.toDouble()) * (180.0 / PI)).toFloat()
        return ((deg % 360f) + 360f) % 360f
    }

    fun hueToRgbUnit(hueDeg: Float, outRgb: FloatArray) {
        hslToRgb(hueDeg, 1.0f, 0.5f, outRgb)
        // Center around neutral so split tone doesn't wildly boost overall exposure
        val avg = (outRgb[0] + outRgb[1] + outRgb[2]) / 3f
        outRgb[0] = (outRgb[0] - avg) * 0.9f
        outRgb[1] = (outRgb[1] - avg) * 0.9f
        outRgb[2] = (outRgb[2] - avg) * 0.9f
    }

    /**
     * White balance matching the OpenGL ES shader formula identically.
     */
    fun applyWhiteBalance(
        r: Float,
        g: Float,
        b: Float,
        temperature: Float,
        tint: Float,
        outRgb: FloatArray
    ) {
        val rGain = (1f + temperature * 0.22f + tint * 0.08f).coerceAtLeast(0.4f)
        val gGain = (1f - tint * 0.16f).coerceAtLeast(0.4f)
        val bGain = (1f - temperature * 0.22f + tint * 0.08f).coerceAtLeast(0.4f)
        val norm = 1f / max(0.2126f * rGain + 0.7152f * gGain + 0.0722f * bGain, 0.1f)
        outRgb[0] = (r * rGain * norm).coerceIn(0f, 1f)
        outRgb[1] = (g * gGain * norm).coerceIn(0f, 1f)
        outRgb[2] = (b * bGain * norm).coerceIn(0f, 1f)
    }

    /**
     * Extended linear-light white balance preserving luminance and preventing gamma hue twist.
     */
    fun applyLinearWhiteBalance(
        lr: Float,
        lg: Float,
        lb: Float,
        temperature: Float,
        tint: Float,
        outLin: FloatArray
    ) {
        val rGain = (1f + temperature * 0.32f + tint * 0.12f).coerceAtLeast(0.35f)
        val gGain = (1f - tint * 0.22f).coerceAtLeast(0.35f)
        val bGain = (1f - temperature * 0.32f + tint * 0.12f).coerceAtLeast(0.35f)
        val norm = 1f / max(0.2126f * rGain + 0.7152f * gGain + 0.0722f * bGain, 0.1f)
        outLin[0] = max(0f, lr * rGain * norm)
        outLin[1] = max(0f, lg * gGain * norm)
        outLin[2] = max(0f, lb * bGain * norm)
    }

    /**
     * Chromaticity-preserving rational filmic shoulder in extended linear light.
     * Scales RGB uniformly above knee to preserve hue angle, then gently desaturates extreme speculars.
     */
    fun applyHighlightRolloff(
        lr: Float,
        lg: Float,
        lb: Float,
        rolloff: Float,
        outLin: FloatArray
    ) {
        val r = max(0f, lr)
        val g = max(0f, lg)
        val b = max(0f, lb)
        val peak = max(r, max(g, b))
        val knee = lerp(0.92f, 0.52f, rolloff.coerceIn(0f, 1f))
        val scale = if (peak > knee) {
            val excess = peak - knee
            val head = 1f - knee
            val compressed = knee + head * (excess / (excess + head))
            compressed / peak
        } else {
            1f
        }
        var sr = r * scale
        var sg = g * scale
        var sb = b * scale

        // Subtle specular desaturation above 0.90 linear (film emulsion highlight behavior)
        val peakAfter = max(sr, max(sg, sb))
        if (peakAfter > 0.90f) {
            val desatAmt = smoothstep(0.90f, 1.0f, peakAfter) * 0.35f * rolloff.coerceIn(0f, 1f)
            val luma = luma709(sr, sg, sb)
            sr = lerp(sr, luma, desatAmt)
            sg = lerp(sg, luma, desatAmt)
            sb = lerp(sb, luma, desatAmt)
        }
        outLin[0] = sr.coerceIn(0f, 1f)
        outLin[1] = sg.coerceIn(0f, 1f)
        outLin[2] = sb.coerceIn(0f, 1f)
    }

    fun rgbDistanceSq(r1: Float, g1: Float, b1: Float, r2: Float, g2: Float, b2: Float): Float {
        val dr = r1 - r2
        val dg = g1 - g2
        val db = b1 - b2
        return dr * dr + dg * dg + db * db
    }

    fun packRgbHex(r: Float, g: Float, b: Float): Long {
        val ri = (r.coerceIn(0f, 1f) * 255f).roundToInt().toLong()
        val gi = (g.coerceIn(0f, 1f) * 255f).roundToInt().toLong()
        val bi = (b.coerceIn(0f, 1f) * 255f).roundToInt().toLong()
        return (0xFFL shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun cosWeightDeg(hueDeg: Float, centerDeg: Float, halfWidthDeg: Float): Float {
        val dist = abs(hueDiffDeg(hueDeg, centerDeg))
        if (dist >= halfWidthDeg) return 0f
        val u = dist / halfWidthDeg
        return (0.5f + 0.5f * cos(u * PI)).toFloat()
    }

    fun hueCosSin(deg: Float): Pair<Float, Float> {
        val rad = deg * (PI / 180.0)
        return cos(rad).toFloat() to sin(rad).toFloat()
    }
}
