package com.notboringcam.app

import com.notboringcam.app.color.Lut3DGenerator
import com.notboringcam.app.model.ColorGradeParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpticalLightAndColorTest {

    @Test
    fun highlightProtectLiftsShadowsWithoutBlowingHighlights() {
        val neutral = ColorGradeParams()
        val outOff = FloatArray(3)
        val outOn = FloatArray(3)

        // Deep shadow should lift noticeably when HL-Safe is enabled
        Lut3DGenerator.applyColorGradePixel(0.18f, 0.18f, 0.18f, neutral, outOff, highlightProtect = false)
        Lut3DGenerator.applyColorGradePixel(0.18f, 0.18f, 0.18f, neutral, outOn, highlightProtect = true)
        assertTrue("Expected shadow lift under HL-Safe (${outOn[0]} vs ${outOff[0]})", outOn[0] > outOff[0] + 0.015f)

        // Bright highlight should compress softly via boosted HL-Safe roll-off without clipping past 1.0
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.95f, 0.95f, neutral, outOff, highlightProtect = false)
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.95f, 0.95f, neutral, outOn, highlightProtect = true)
        assertTrue("Expected HL-Safe highlight <= standard (${outOn[0]} vs ${outOff[0]})", outOn[0] <= outOff[0] + 0.001f)
        assertTrue("Expected HL-Safe highlight stays bright (${outOn[0]})", outOn[0] in 0.85f..0.999f)
    }

    @Test
    fun linearHighlightRolloffCompressesExtremesAndPreservesHue() {
        val out = FloatArray(3)
        com.notboringcam.app.color.ColorSpaces.applyHighlightRolloff(2.5f, 1.5f, 0.7f, 0.5f, out)
        assertTrue("Expected compressed peak < 1.0, got ${out[0]}", out[0] in 0.75f..0.999f)
        assertTrue("Expected ordering R > G > B preserved", out[0] > out[1] && out[1] > out[2])

        val hslIn = FloatArray(3)
        val hslOut = FloatArray(3)
        com.notboringcam.app.color.ColorSpaces.rgbToHsl(0.95f, 0.57f, 0.27f, hslIn)
        val grade = ColorGradeParams(exposureEv = 0.8f, highlightRolloff = 0.65f)
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.57f, 0.27f, grade, out)
        com.notboringcam.app.color.ColorSpaces.rgbToHsl(out[0], out[1], out[2], hslOut)
        val hueDrift = kotlin.math.abs(com.notboringcam.app.color.ColorSpaces.hueDiffDeg(hslIn[0], hslOut[0]))
        assertTrue("Expected hue preserved within 8 deg, got drift=$hueDrift", hueDrift < 8f)
    }

    @Test
    fun tpdfDitheringIsBoundedAndPreventsOutOfGamut() {
        val grad = com.notboringcam.app.color.RgbImage.fromGenerator(64, 16) { x, y, out ->
            val v = x / 63f
            out[0] = v
            out[1] = v
            out[2] = v
        }
        val out = com.notboringcam.app.color.CpuBurnInProcessor.process(
            source = grad,
            grade = ColorGradeParams(highlightRolloff = 0f),
            grainSeed = 7.5f
        )
        val maxBound = 1.01f / 255f
        var nonZeroDeltaCount = 0
        for (i in out.rgb.indices) {
            val v = out.rgb[i]
            assertTrue("Expected clamped [0,1], got $v", v in 0f..1f)
            val diff = kotlin.math.abs(v - grad.rgb[i])
            assertTrue("Expected TPDF perturbation <= $maxBound, got $diff at idx $i", diff <= maxBound)
            if (diff > 1e-6f) nonZeroDeltaCount++
        }
        assertTrue("Expected TPDF dither to perturb gradient pixels", nonZeroDeltaCount > 100)
    }
}
