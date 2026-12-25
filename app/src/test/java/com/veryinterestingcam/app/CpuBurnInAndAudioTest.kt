package com.veryinterestingcam.app

import com.veryinterestingcam.app.audio.TactileSoundSynthesizer
import com.veryinterestingcam.app.color.CpuBurnInProcessor
import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.ColorGradeParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CpuBurnInAndAudioTest {

    @Test
    fun aspectRatioCropMatchesTargetRatios() {
        val scene = CpuBurnInProcessor.generateCalibrationScene(400, 300)

        val sq = CpuBurnInProcessor.process(scene, ColorGradeParams(), aspectRatio = AspectRatioMode.RATIO_1_1)
        assertEquals(300, sq.width)
        assertEquals(300, sq.height)

        val wide = CpuBurnInProcessor.process(scene, ColorGradeParams(), aspectRatio = AspectRatioMode.RATIO_16_9)
        val ratio = wide.width.toFloat() / wide.height.toFloat()
        assertEquals(16f / 9f, ratio, 0.02f)

        val xpan = CpuBurnInProcessor.process(scene, ColorGradeParams(), aspectRatio = AspectRatioMode.RATIO_XPAN)
        assertEquals(65f / 24f, xpan.width.toFloat() / xpan.height.toFloat(), 0.05f)
    }

    @Test
    fun monochromeGrainAndVignetteBurnInProperly() {
        val scene = CpuBurnInProcessor.generateCalibrationScene(160, 120)
        val graded = CpuBurnInProcessor.process(
            scene,
            ColorGradeParams(monochrome = true, vignette = 0.7f, grainAmount = 0.0f)
        )
        // Verify R == G == B for monochrome output
        for (i in 0 until graded.width * graded.height) {
            val r = graded.rgb[i * 3]
            val g = graded.rgb[i * 3 + 1]
            val b = graded.rgb[i * 3 + 2]
            assertEquals(r, g, 1e-4f)
            assertEquals(g, b, 1e-4f)
        }
        // Corner should be darker than center due to vignette (compare uniform gray region or synthetic copy)
        val flat = com.veryinterestingcam.app.color.RgbImage.fromGenerator(120, 120) { _, _, out ->
            out[0] = 0.6f; out[1] = 0.6f; out[2] = 0.6f
        }
        val vigOut = CpuBurnInProcessor.process(flat, ColorGradeParams(vignette = 0.8f))
        assertTrue(vigOut.getR(0, 0) < vigOut.getR(60, 60) * 0.75f)
    }

    @Test
    fun tactileSoundsSynthesizeNonSilentDecayingPcmWaveforms() {
        val waveforms = listOf(
            TactileSoundSynthesizer.generateDialTickPcm(),
            TactileSoundSynthesizer.generateShutterClickPcm(),
            TactileSoundSynthesizer.generateToggleClackPcm(),
            TactileSoundSynthesizer.generatePresetSnapPcm()
        )
        for (pcm in waveforms) {
            assertTrue("Waveform too short", pcm.size > 200)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("Waveform nearly silent: $peak", peak > 2500)
            assertTrue("Waveform clipped: $peak", peak <= 32767)
            val tailPeak = pcm.takeLast(40).maxOf { abs(it.toInt()) }
            assertTrue("Waveform tail did not decay ($tailPeak vs $peak)", tailPeak < peak / 2)
        }
    }
}
