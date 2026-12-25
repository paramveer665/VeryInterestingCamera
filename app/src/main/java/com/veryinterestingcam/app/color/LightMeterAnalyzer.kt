package com.veryinterestingcam.app.color

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class LightMeterTelemetry(
    val lumaBins: FloatArray,
    val redBins: FloatArray,
    val greenBins: FloatArray,
    val blueBins: FloatArray,
    val highlightClipPercent: Float,
    val shadowCrushPercent: Float,
    val dynamicRangeStops: Float,
    val estimatedKelvin: Int,
    val advisory: String
)

/**
 * Pure-Kotlin real-time light meter calculating 32-bin RGB/Luma histograms,
 * clipping/crush percentages, dynamic-range stops, McCamy CCT Kelvin, and scene advisories.
 */
object LightMeterAnalyzer {

    const val BIN_COUNT = 32

    fun analyzeRgbImage(image: RgbImage): LightMeterTelemetry {
        val total = image.width * image.height
        val lumaCounts = IntArray(BIN_COUNT)
        val rCounts = IntArray(BIN_COUNT)
        val gCounts = IntArray(BIN_COUNT)
        val bCounts = IntArray(BIN_COUNT)
        val lumas = FloatArray(total)

        var clipped = 0
        var crushed = 0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0

        var ptr = 0
        for (i in 0 until total) {
            val r = image.rgb[ptr++].coerceIn(0f, 1f)
            val g = image.rgb[ptr++].coerceIn(0f, 1f)
            val b = image.rgb[ptr++].coerceIn(0f, 1f)
            accumulatePixel(r, g, b, i, lumas, lumaCounts, rCounts, gCounts, bCounts)
            if (max(r, max(g, b)) > 0.97f) clipped++
            val lum = lumas[i]
            if (lum < 0.025f) crushed++
            sumR += r
            sumG += g
            sumB += b
        }
        return finalizeTelemetry(
            total = total,
            lumas = lumas,
            lumaCounts = lumaCounts,
            rCounts = rCounts,
            gCounts = gCounts,
            bCounts = bCounts,
            clipped = clipped,
            crushed = crushed,
            meanR = (sumR / max(1, total)).toFloat(),
            meanG = (sumG / max(1, total)).toFloat(),
            meanB = (sumB / max(1, total)).toFloat()
        )
    }

    /**
     * Analyzes tightly or stride-padded RGBA_8888 preview buffers emitted by CameraX ImageAnalysis.
     */
    fun analyzeRgbaBuffer(
        bytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int = 4
    ): LightMeterTelemetry {
        val step = if (width * height > 2400) 2 else 1
        val estTotal = ((width + step - 1) / step) * ((height + step - 1) / step)
        val lumaCounts = IntArray(BIN_COUNT)
        val rCounts = IntArray(BIN_COUNT)
        val gCounts = IntArray(BIN_COUNT)
        val bCounts = IntArray(BIN_COUNT)
        val lumas = FloatArray(estTotal)

        var idx = 0
        var clipped = 0
        var crushed = 0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0

        var y = 0
        while (y < height) {
            val rowOff = y * rowStride
            var x = 0
            while (x < width && idx < estTotal) {
                val p = rowOff + x * pixelStride
                if (p + 2 < bytes.size) {
                    val r = (bytes[p].toInt() and 0xFF) / 255f
                    val g = (bytes[p + 1].toInt() and 0xFF) / 255f
                    val b = (bytes[p + 2].toInt() and 0xFF) / 255f
                    accumulatePixel(r, g, b, idx, lumas, lumaCounts, rCounts, gCounts, bCounts)
                    if (max(r, max(g, b)) > 0.97f) clipped++
                    if (lumas[idx] < 0.025f) crushed++
                    sumR += r
                    sumG += g
                    sumB += b
                    idx++
                }
                x += step
            }
            y += step
        }

        val usedLumas = if (idx == lumas.size) lumas else lumas.copyOf(idx)
        val total = max(1, idx)
        return finalizeTelemetry(
            total = total,
            lumas = usedLumas,
            lumaCounts = lumaCounts,
            rCounts = rCounts,
            gCounts = gCounts,
            bCounts = bCounts,
            clipped = clipped,
            crushed = crushed,
            meanR = (sumR / total).toFloat(),
            meanG = (sumG / total).toFloat(),
            meanB = (sumB / total).toFloat()
        )
    }

    private fun accumulatePixel(
        r: Float,
        g: Float,
        b: Float,
        idx: Int,
        lumas: FloatArray,
        lumaCounts: IntArray,
        rCounts: IntArray,
        gCounts: IntArray,
        bCounts: IntArray
    ) {
        val lum = ColorSpaces.luma709(r, g, b).coerceIn(0f, 1f)
        lumas[idx] = lum
        lumaCounts[min(BIN_COUNT - 1, (lum * BIN_COUNT).toInt())]++
        rCounts[min(BIN_COUNT - 1, (r * BIN_COUNT).toInt())]++
        gCounts[min(BIN_COUNT - 1, (g * BIN_COUNT).toInt())]++
        bCounts[min(BIN_COUNT - 1, (b * BIN_COUNT).toInt())]++
    }

    private fun finalizeTelemetry(
        total: Int,
        lumas: FloatArray,
        lumaCounts: IntArray,
        rCounts: IntArray,
        gCounts: IntArray,
        bCounts: IntArray,
        clipped: Int,
        crushed: Int,
        meanR: Float,
        meanG: Float,
        meanB: Float
    ): LightMeterTelemetry {
        val maxL = lumaCounts.maxOrNull()?.coerceAtLeast(1) ?: 1
        val maxC = max(
            rCounts.maxOrNull() ?: 1,
            max(gCounts.maxOrNull() ?: 1, bCounts.maxOrNull() ?: 1)
        ).coerceAtLeast(1)

        val lumaBins = FloatArray(BIN_COUNT) { i -> lumaCounts[i].toFloat() / maxL }
        val redBins = FloatArray(BIN_COUNT) { i -> rCounts[i].toFloat() / maxC }
        val greenBins = FloatArray(BIN_COUNT) { i -> gCounts[i].toFloat() / maxC }
        val blueBins = FloatArray(BIN_COUNT) { i -> bCounts[i].toFloat() / maxC }

        val sorted = lumas.copyOf().also { it.sort() }
        val p05 = if (sorted.isNotEmpty()) sorted[((sorted.size - 1) * 0.05f).toInt()] else 0f
        val p50 = if (sorted.isNotEmpty()) sorted[((sorted.size - 1) * 0.50f).toInt()] else 0f
        val p95 = if (sorted.isNotEmpty()) sorted[((sorted.size - 1) * 0.95f).toInt()] else 0f

        val p05Lin = max(ColorSpaces.srgbToLinear(p05), 0.0005f)
        val p95Lin = max(ColorSpaces.srgbToLinear(p95), p05Lin + 0.0001f)
        val drStops = (ln((p95Lin / p05Lin).toDouble()) / ln(2.0)).toFloat().coerceIn(0f, 12f)

        val clipPct = clipped * 100f / max(1, total)
        val crushPct = crushed * 100f / max(1, total)
        val kelvin = estimateKelvinMcCamy(meanR, meanG, meanB)

        val advisory = when {
            clipPct >= 4.0f -> "CLIPPING · DIAL -EV"
            drStops >= 8.2f && clipPct >= 1.2f -> "HIGH CONTRAST · HL SAFE"
            crushPct >= 18.0f && p50 < 0.25f -> "SHADOWS CRUSHED"
            p50 < 0.20f -> "LOW LIGHT · STEADY"
            else -> "BALANCED"
        }

        return LightMeterTelemetry(
            lumaBins = lumaBins,
            redBins = redBins,
            greenBins = greenBins,
            blueBins = blueBins,
            highlightClipPercent = clipPct,
            shadowCrushPercent = crushPct,
            dynamicRangeStops = drStops,
            estimatedKelvin = kelvin,
            advisory = advisory
        )
    }

    /**
     * Approximates Correlated Color Temperature (CCT) via McCamy's cubic polynomial on sRGB -> XYZ.
     */
    private fun estimateKelvinMcCamy(rSrgb: Float, gSrgb: Float, bSrgb: Float): Int {
        val r = ColorSpaces.srgbToLinear(rSrgb)
        val g = ColorSpaces.srgbToLinear(gSrgb)
        val b = ColorSpaces.srgbToLinear(bSrgb)
        val x = 0.4124f * r + 0.3576f * g + 0.1805f * b
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val z = 0.0193f * r + 0.1192f * g + 0.9505f * b
        val sum = x + y + z
        if (sum < 1e-4f) return 5500
        val cx = x / sum
        val cy = y / sum
        val n = (cx - 0.3320f) / (0.1858f - cy).let { if (kotlin.math.abs(it) < 1e-4f) 1e-4f else it }
        val cct = 449.0 * n.toDouble().pow(3.0) + 3525.0 * n.toDouble().pow(2.0) + 6823.3 * n.toDouble() + 5520.33
        return cct.roundToInt().coerceIn(2200, 11000)
    }
}
