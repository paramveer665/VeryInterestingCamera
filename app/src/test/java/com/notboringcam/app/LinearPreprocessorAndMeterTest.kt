package com.notboringcam.app

import com.notboringcam.app.color.ColorSpaces
import com.notboringcam.app.color.LinearLightPreprocessor
import com.notboringcam.app.color.RgbImage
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
}
