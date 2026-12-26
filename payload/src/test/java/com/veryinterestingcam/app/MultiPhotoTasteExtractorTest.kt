package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.CpuBurnInProcessor
import com.veryinterestingcam.app.color.MultiPhotoTasteExtractor
import com.veryinterestingcam.app.color.RgbImage
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.PresetSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiPhotoTasteExtractorTest {

    @Test
    fun detectsWarmFadedFilmStyleFromMultiplePhotos() {
        val base = CpuBurnInProcessor.generateCalibrationScene(160, 120)
        val style = ColorGradeParams(
            temperature = 0.42f,
            fade = 0.16f,
            grainAmount = 0.42f,
            vignette = 0.38f,
            contrast = -0.10f
        )
        val edited1 = CpuBurnInProcessor.process(base, style, grainSeed = 3.1f)
        val edited2 = CpuBurnInProcessor.process(base, style.copy(temperature = 0.38f), grainSeed = 9.7f)
        val edited3 = CpuBurnInProcessor.process(base, style.copy(fade = 0.18f), grainSeed = 14.2f)

        val result = MultiPhotoTasteExtractor.analyze(listOf(edited1, edited2, edited3), presetName = "Warm Matte")
        assertEquals(PresetSource.TASTE_PROFILE, result.preset.source)
        assertEquals(3, result.photoCount)
        assertEquals(5, result.paletteHex.size)
        assertEquals(32, result.toneCurvePreview.size)
        assertTrue("Expected positive temperature, got ${result.preset.grade.temperature}", result.preset.grade.temperature > 0.12f)
        assertTrue("Expected lifted fade, got ${result.preset.grade.fade}", result.preset.grade.fade > 0.08f)
        assertTrue("Expected grain > 0.15, got ${result.preset.grade.grainAmount}", result.preset.grade.grainAmount > 0.15f)
        assertTrue("Expected high consistency score, got ${result.consistencyScore}", result.consistencyScore >= 75f)
    }

    @Test
    fun detectsMonochromeReferencePhoto() {
        val base = CpuBurnInProcessor.generateCalibrationScene(128, 96)
        val bw = CpuBurnInProcessor.process(base, ColorGradeParams(monochrome = true, contrast = 0.3f))
        val result = MultiPhotoTasteExtractor.analyze(listOf(bw), presetName = "Noir")
        assertTrue("Expected monochrome detection", result.preset.grade.monochrome)
        assertTrue("Expected MONOCHROME tag", result.styleTags.contains("MONOCHROME"))
        assertEquals(100f, result.consistencyScore, 0.01f)
    }

    @Test
    fun singleCoolHighContrastPhotoProducesCoolPreset() {
        val base = RgbImage.fromGenerator(128, 96) { x, _, out ->
            val t = x / 127f
            out[0] = t
            out[1] = t
            out[2] = t
        }
        val cool = CpuBurnInProcessor.process(base, ColorGradeParams(temperature = -0.55f, contrast = 0.45f))
        val result = MultiPhotoTasteExtractor.analyze(listOf(cool), presetName = "Ice")
        assertTrue("Expected cool temperature < -0.1, got ${result.preset.grade.temperature}", result.preset.grade.temperature < -0.1f)
        assertTrue("Expected positive contrast, got ${result.preset.grade.contrast}", result.preset.grade.contrast > 0.05f)
    }
}
