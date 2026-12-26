package com.veryinterestingcam.app.color

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin linear-light pre-processor utilities for RAW/clean sensor conditioning:
 * 1) 16-bit Bayer/sensor linear normalization subtracting optical black level.
 * 2) Single/two-channel clipped highlight reconstruction to avoid pink/magenta skies.
 * 3) OKLab shadow-only chroma denoising keeping luminance sharpness 100% intact.
 */
object LinearLightPreprocessor {

    fun normalizeLinearRaw(
        raw16: IntArray,
        width: Int,
        height: Int,
        blackLevel: Int,
        whiteLevel: Int
    ): FloatArray {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        require(raw16.size == width * height) { "Expected ${width * height} samples, got ${raw16.size}" }
        val span = max(1, whiteLevel - blackLevel).toFloat()
        val out = FloatArray(raw16.size)
        for (i in raw16.indices) {
            out[i] = ((raw16[i] - blackLevel) / span).coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Reconstructs partially clipped highlights (e.g., blown red/blue leaving green intact or
     * pink/magenta sky clipping) by softly pulling clipped channels toward the unclipped structure
     * and neutral luminance ratio.
     */
    fun reconstructClippedHighlights(image: RgbImage, clipThreshold: Float = 0.96f): RgbImage {
        val w = image.width
        val h = image.height
        val out = image.rgb.copyOf()
        val n = w * h

        for (i in 0 until n) {
            val p = i * 3
            val r = out[p]
            val g = out[p + 1]
            val b = out[p + 2]

            val rClip = r >= clipThreshold
            val gClip = g >= clipThreshold
            val bClip = b >= clipThreshold
            val clipCount = (if (rClip) 1 else 0) + (if (gClip) 1 else 0) + (if (bClip) 1 else 0)

            // Only repair partial clipping (1 or 2 channels saturated -> magenta/yellow false color)
            if (clipCount == 1 || clipCount == 2) {
                val maxUnclipped = when {
                    !gClip -> g
                    !rClip && !bClip -> (r + b) * 0.5f
                    !rClip -> r
                    else -> b
                }
                val blend = ColorSpaces.smoothstep(clipThreshold - 0.04f, 1.0f, max(r, max(g, b)))
                val target = ColorSpaces.lerp(maxUnclipped, 0.985f, blend * 0.55f)
                out[p] = ColorSpaces.lerp(r, target, blend * (if (rClip) 0.85f else 0.35f)).coerceIn(0f, 1f)
                out[p + 1] = ColorSpaces.lerp(g, target, blend * (if (gClip) 0.85f else 0.35f)).coerceIn(0f, 1f)
                out[p + 2] = ColorSpaces.lerp(b, target, blend * (if (bClip) 0.85f else 0.35f)).coerceIn(0f, 1f)
            }
        }
        return RgbImage(w, h, out)
    }

    /**
     * 3x3 chroma-only smoothing strictly in OKLab (a, b) weighted to deep shadows (L < 0.32).
     * Leaves luminance L completely untouched so fine edges and grain stay razor sharp.
     */
    fun denoiseShadowChromaOklab(image: RgbImage, strength: Float = 0.5f): RgbImage {
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.005f || image.width < 3 || image.height < 3) return image.copy()

        val w = image.width
        val h = image.height
        val n = w * h
        val lArr = FloatArray(n)
        val aArr = FloatArray(n)
        val bArr = FloatArray(n)
        val lab = FloatArray(3)

        for (i in 0 until n) {
            val p = i * 3
            ColorSpaces.srgbToOklab(image.rgb[p], image.rgb[p + 1], image.rgb[p + 2], lab)
            lArr[i] = lab[0]
            aArr[i] = lab[1]
            bArr[i] = lab[2]
        }

        val out = FloatArray(n * 3)
        val rgb = FloatArray(3)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val L = lArr[idx]
                val a0 = aArr[idx]
                val b0 = bArr[idx]
                val shadowWeight = (1f - ColorSpaces.smoothstep(0.18f, 0.46f, L)) * s

                if (shadowWeight <= 0.01f) {
                    val p = idx * 3
                    out[p] = image.rgb[p]
                    out[p + 1] = image.rgb[p + 1]
                    out[p + 2] = image.rgb[p + 2]
                    continue
                }

                var sumA = 0f
                var sumB = 0f
                var wSum = 0f
                val y0 = max(0, y - 1)
                val y1 = min(h - 1, y + 1)
                val x0 = max(0, x - 1)
                val x1 = min(w - 1, x + 1)

                for (ny in y0..y1) {
                    val row = ny * w
                    for (nx in x0..x1) {
                        val nIdx = row + nx
                        val dl = L - lArr[nIdx]
                        // Edge-stopping luminance similarity weight keeps chroma from bleeding across objects
                        val wt = 1f / (1f + dl * dl * 90f)
                        sumA += aArr[nIdx] * wt
                        sumB += bArr[nIdx] * wt
                        wSum += wt
                    }
                }

                val filtA = if (wSum > 0f) sumA / wSum else a0
                val filtB = if (wSum > 0f) sumB / wSum else b0
                val outA = ColorSpaces.lerp(a0, filtA, shadowWeight)
                val outB = ColorSpaces.lerp(b0, filtB, shadowWeight)

                ColorSpaces.oklabToSrgb(L, outA, outB, rgb)
                val p = idx * 3
                out[p] = rgb[0]
                out[p + 1] = rgb[1]
                out[p + 2] = rgb[2]
            }
        }
        return RgbImage(w, h, out)
    }
}
