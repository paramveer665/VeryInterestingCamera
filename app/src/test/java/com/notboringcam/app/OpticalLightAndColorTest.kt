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

        // Bright highlight should stay controlled without clipping past 1.0
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.95f, 0.95f, neutral, outOff, highlightProtect = false)
        Lut3DGenerator.applyColorGradePixel(0.95f, 0.95f, 0.95f, neutral, outOn, highlightProtect = true)
        assertEquals(outOff[0], outOn[0], 0.01f)
        assertTrue(outOn[0] <= 1.0f)
    }
}
