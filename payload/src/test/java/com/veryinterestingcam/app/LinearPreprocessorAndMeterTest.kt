package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.ColorSpaces
import com.veryinterestingcam.app.color.LinearLightPreprocessor
import com.veryinterestingcam.app.color.RgbImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LinearPreprocessorAndMeterTest {

    @Test
    fun normalizeLinearRawSubtractsBlackLevelAndClamps() {
        val raw = intArrayOf(64, 544, 1023, 1200)
        val norm = LinearLightPreprocessor.normalizeLinearRaw(raw, width = 2, height = 2, blackLevel = 64, whiteLevel = 1023)
        assertEquals(0.0f, norm[0], 1e-4f)
        assertEquals(0.5005f, norm[1], 1e-2f)
        assertEquals(1.0f, norm[2], 1e-4f)
        assertEquals(1.0f, norm[3], 1e-4f)
    }

    @Test
    fun reconstructClippedHighlightsTamesMagentaBlowout() {
        // R & B clipped to 1.0 while green sits lower at 0.72 (typical magenta blowout)
        val blown = RgbImage.fromGenerator(4, 4) { _, _, out ->
            out[0] = 1.0f; out[1] = 0.72f; out[2] = 1.0f
        }
        val fixed = LinearLightPreprocessor.reconstructClippedHighlights(blown, clipThreshold = 0.96f)
        val spreadBefore = abs(1.0f - 0.72f)
        val spreadAfter = abs(fixed.getR(1, 1) - fixed.getG(1, 1))
        assertTrue("Expected magenta spread reduced ($spreadAfter vs $spreadBefore)", spreadAfter < spreadBefore * 0.55f)
    }

    @Test
    fun shadowChromaDenoiseSmoothsColorNoiseWhileKeepingLuminance() {
        val noisy = RgbImage.fromGenerator(16, 16) { x, y, out ->
            val sign = if ((x + y) % 2 == 0) 0.045f else -0.045f
            out[0] = (0.14f + sign).coerceIn(0f, 1f)
            out[1] = 0.14f
            out[2] = (0.14f - sign).coerceIn(0f, 1f)
        }
        val clean = LinearLightPreprocessor.denoiseShadowChromaOklab(noisy, strength = 0.85f)

        val lBefore = ColorSpaces.luma709(noisy.getR(8, 8), noisy.getG(8, 8), noisy.getB(8, 8))
        val lAfter = ColorSpaces.luma709(clean.getR(8, 8), clean.getG(8, 8), clean.getB(8, 8))
        assertEquals("Luminance should remain preserved", lBefore, lAfter, 0.02f)

        val chromaBefore = abs(noisy.getR(8, 8) - noisy.getB(8, 8))
        val chromaAfter = abs(clean.getR(8, 8) - clean.getB(8, 8))
        assertTrue("Chroma noise should shrink ($chromaAfter vs $chromaBefore)", chromaAfter < chromaBefore * 0.5f)
    }

    @Test
    fun lightMeterDetectsClippingCrushDynamicRangeAndKelvin() {
        val bright = RgbImage.fromGenerator(16, 16) { _, _, out ->
            out[0] = 0.99f; out[1] = 0.99f; out[2] = 0.99f
        }
        val bRes = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbImage(bright)
        assertTrue("Expected clipping >= 99%, got ${bRes.highlightClipPercent}", bRes.highlightClipPercent >= 99f)
        assertTrue(bRes.advisory.contains("CLIP"))

        val dark = RgbImage.fromGenerator(16, 16) { _, _, out ->
            out[0] = 0.01f; out[1] = 0.01f; out[2] = 0.01f
        }
        val dRes = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbImage(dark)
        assertTrue("Expected crush >= 99%, got ${dRes.shadowCrushPercent}", dRes.shadowCrushPercent >= 99f)

        val highDr = RgbImage.fromGenerator(32, 8) { x, _, out ->
            val v = if (x < 16) 0.02f else 0.98f
            out[0] = v; out[1] = v; out[2] = v
        }
        val drRes = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbImage(highDr)
        assertTrue("Expected DR > 7 stops, got ${drRes.dynamicRangeStops}", drRes.dynamicRangeStops > 7f)

        val warm = RgbImage.fromGenerator(8, 8) { _, _, out ->
            out[0] = 0.95f; out[1] = 0.72f; out[2] = 0.45f
        }
        val cool = RgbImage.fromGenerator(8, 8) { _, _, out ->
            out[0] = 0.45f; out[1] = 0.72f; out[2] = 0.98f
        }
        val wK = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbImage(warm).estimatedKelvin
        val cK = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbImage(cool).estimatedKelvin
        assertTrue("Expected cool scene Kelvin ($cK) > warm scene Kelvin ($wK)", cK > wK)

        // RGBA buffer parity
        val rgba = ByteArray(4 * 4 * 4)
        for (i in 0 until 16) {
            rgba[i * 4] = 250.toByte()
            rgba[i * 4 + 1] = 250.toByte()
            rgba[i * 4 + 2] = 250.toByte()
            rgba[i * 4 + 3] = 255.toByte()
        }
        val rgbaRes = com.veryinterestingcam.app.color.LightMeterAnalyzer.analyzeRgbaBuffer(rgba, 4, 4, 16)
        assertTrue(rgbaRes.highlightClipPercent >= 99f)
    }
}
