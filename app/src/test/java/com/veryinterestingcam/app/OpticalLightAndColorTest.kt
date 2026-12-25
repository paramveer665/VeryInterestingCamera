package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.Lut3DGenerator
import com.veryinterestingcam.app.model.ColorGradeParams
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
        com.veryinterestingcam.app.color.ColorSpaces.applyHighlightRolloff(2.5f, 1.5f, 0.7f, 0.5f, out)
        assertTrue("Expected compressed peak < 1.0, got ${out[0]}", out[0] in 0.75f..0.999f)
        assertTrue("Expected ordering R > G > B preserved", out[0] > out[1] && out[1] > out[2])

        val hslIn = FloatArray(3)
        val hslOut = FloatArray(3)
        com.veryinterestingcam.app.color.ColorSpaces.rgbToHsl(0.95f, 0.57f, 0.27f, hslIn)
        val grade = ColorGradeParams(exposureEv = 0.8f, highlightRolloff = 0.65f)
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.57f, 0.27f, grade, out)
        com.veryinterestingcam.app.color.ColorSpaces.rgbToHsl(out[0], out[1], out[2], hslOut)
        val hueDrift = kotlin.math.abs(com.veryinterestingcam.app.color.ColorSpaces.hueDiffDeg(hslIn[0], hslOut[0]))
        assertTrue("Expected hue preserved within 8 deg, got drift=$hueDrift", hueDrift < 8f)
    }

    @Test
    fun tpdfDitheringIsBoundedAndPreventsOutOfGamut() {
        val grad = com.veryinterestingcam.app.color.RgbImage.fromGenerator(64, 16) { x, _, out ->
            val v = x / 63f
            out[0] = v
            out[1] = v
            out[2] = v
        }
        val out = com.veryinterestingcam.app.color.CpuBurnInProcessor.process(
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

    @Test
    fun skinProtectionModeratesSkinShiftsWhilePreservingBlueSky() {
        val aggressiveBands = com.veryinterestingcam.app.model.HslBandAdjustment.neutralList().toMutableList().apply {
            this[0] = com.veryinterestingcam.app.model.HslBandAdjustment(hueShiftDeg = -22f, saturation = 0.65f)
            this[1] = com.veryinterestingcam.app.model.HslBandAdjustment(hueShiftDeg = -22f, saturation = 0.65f)
            this[5] = com.veryinterestingcam.app.model.HslBandAdjustment(hueShiftDeg = 18f, saturation = 0.55f)
        }
        val unprotected = ColorGradeParams(
            highlightRolloff = 0f,
            saturation = 0.45f,
            hslBands = aggressiveBands,
            skinProtection = 0f
        )
        val protected = unprotected.copy(skinProtection = 0.85f)

        val skin = floatArrayOf(0.76f, 0.56f, 0.45f)
        val sky = floatArrayOf(0.22f, 0.50f, 0.86f)
        val outUnp = FloatArray(3)
        val outPro = FloatArray(3)

        fun dist(a: FloatArray, b: FloatArray): Float {
            val dr = a[0] - b[0]; val dg = a[1] - b[1]; val db = a[2] - b[2]
            return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
        }

        Lut3DGenerator.applyColorGradePixel(skin[0], skin[1], skin[2], unprotected, outUnp)
        Lut3DGenerator.applyColorGradePixel(skin[0], skin[1], skin[2], protected, outPro)
        val driftUnp = dist(skin, outUnp)
        val driftPro = dist(skin, outPro)
        assertTrue("Expected skin guard to reduce skin drift ($driftPro vs $driftUnp)", driftPro < driftUnp * 0.65f)

        Lut3DGenerator.applyColorGradePixel(sky[0], sky[1], sky[2], unprotected, outUnp)
        Lut3DGenerator.applyColorGradePixel(sky[0], sky[1], sky[2], protected, outPro)
        val skyDiff = dist(outUnp, outPro)
        assertEquals("Expected blue sky shift unaffected by skin protection", 0f, skyDiff, 0.0005f)
    }

    @Test
    fun calibratedLutMaintainsNeutralDiagonalMonotonicity() {
        val before = com.veryinterestingcam.app.color.CpuBurnInProcessor.generateCalibrationScene(96, 72)
        val after = com.veryinterestingcam.app.color.CpuBurnInProcessor.process(
            source = before,
            grade = ColorGradeParams(contrast = 0.35f, fade = 0.06f, temperature = 0.25f)
        )
        val res = com.veryinterestingcam.app.color.BeforeAfterLutCalibrator.calibrate(before, after, lutSize = 17)
        val lut = com.veryinterestingcam.app.color.Lut3D(res.lutSize, res.lut3DData, "test")
        val prev = FloatArray(3)
        val cur = FloatArray(3)
        lut.sampleTrilinear(0f, 0f, 0f, prev)
        for (i in 1 until 17) {
            val t = i / 16f
            lut.sampleTrilinear(t, t, t, cur)
            for (c in 0..2) {
                assertTrue("Expected monotonic neutral channel $c at t=$t (${cur[c]} < ${prev[c]})", cur[c] + 1e-5f >= prev[c])
            }
            cur.copyInto(prev)
        }
    }
}
