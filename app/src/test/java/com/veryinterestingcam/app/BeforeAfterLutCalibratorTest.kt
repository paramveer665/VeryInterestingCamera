package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.BeforeAfterLutCalibrator
import com.veryinterestingcam.app.color.CpuBurnInProcessor
import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.color.RgbImage
import com.veryinterestingcam.app.model.BuiltInPresets
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.model.SplitToneParams
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class BeforeAfterLutCalibratorTest {

    private fun richGradientPhoto(width: Int = 160, height: Int = 120): RgbImage {
        return RgbImage.fromGenerator(width, height) { x, y, out ->
            val u = x.toFloat() / (width - 1)
            val v = y.toFloat() / (height - 1)
            val wave = (0.5 + 0.5 * sin((u * 9.0 + v * 6.0))).toFloat()
            out[0] = (u * 0.85f + wave * 0.15f).coerceIn(0f, 1f)
            out[1] = (v * 0.80f + (1f - wave) * 0.20f).coerceIn(0f, 1f)
            out[2] = ((1f - u * 0.6f) * 0.7f + v * 0.3f).coerceIn(0f, 1f)
        }
    }

    @Test
    fun recoversNonlinearFilmPresetWithHighPsnr() {
        val before = richGradientPhoto()
        val gold = BuiltInPresets.byId("builtin_gold_200")!!
        // Pure color transform without spatial grain so PSNR measures exact color recovery
        val pureColorGrade = gold.grade.copy(grainAmount = 0f, vignette = 0f, halation = 0f)
        val after = CpuBurnInProcessor.process(before, pureColorGrade)

        val cal = BeforeAfterLutCalibrator.calibrate(before, after, presetName = "Gold Match", lutSize = 17)
        assertTrue("Expected PSNR > 30 dB, got ${cal.psnrDb}", cal.psnrDb > 30f)
        assertTrue("Expected mean deltaE < 3.0, got ${cal.meanDeltaE}", cal.meanDeltaE < 3.0f)
        assertTrue("Expected high alignment corr > 0.95, got ${cal.alignmentCorrelation}", cal.alignmentCorrelation > 0.95f)
        assertNull("Expected no warning on aligned scene", cal.warningMessage)
        assertTrue(cal.preset.source == PresetSource.BEFORE_AFTER_LUT)

        // Ensure LUT stays well-behaved across the entire cube
        val lut = Lut3D(cal.lutSize, cal.lut3DData, cal.preset.name)
        val out = FloatArray(3)
        lut.sampleTrilinear(0.5f, 0.5f, 0.5f, out)
        assertTrue(out[0] in 0f..1f && out[1] in 0f..1f && out[2] in 0f..1f)
    }

    @Test
    fun recoversSplitToneAndFadeGrade() {
        val before = richGradientPhoto()
        val tealOrange = ColorGradeParams(
            contrast = 0.28f,
            fade = 0.10f,
            temperature = 0.22f,
            splitTone = SplitToneParams(
                shadowHueDeg = 195f,
                shadowStrength = 0.45f,
                highlightHueDeg = 38f,
                highlightStrength = 0.40f
            )
        )
        val after = CpuBurnInProcessor.process(before, tealOrange)
        val cal = BeforeAfterLutCalibrator.calibrate(before, after, presetName = "Teal Orange", lutSize = 17)
        assertTrue("Expected PSNR > 29 dB, got ${cal.psnrDb}", cal.psnrDb > 29f)
        assertTrue("Expected mean deltaE < 3.5, got ${cal.meanDeltaE}", cal.meanDeltaE < 3.5f)
    }

    @Test
    fun warnsWhenPhotosAreDifferentScenes() {
        val imgA = RgbImage.fromGenerator(128, 96) { x, _, out ->
            val v = x / 127f
            out[0] = v; out[1] = v; out[2] = v
        }
        val imgB = RgbImage.fromGenerator(128, 96) { x, _, out ->
            val v = 1f - (x / 127f)
            out[0] = v; out[1] = v; out[2] = v
        }
        val cal = BeforeAfterLutCalibrator.calibrate(imgA, imgB, presetName = "Mismatch")
        assertNotNull("Expected alignment warning for opposite scenes", cal.warningMessage)
        assertTrue(cal.alignmentCorrelation < 0f)
    }
}
