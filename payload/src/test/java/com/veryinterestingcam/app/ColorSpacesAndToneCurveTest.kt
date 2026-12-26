package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.ColorSpaces
import com.veryinterestingcam.app.color.MonotoneCurve
import com.veryinterestingcam.app.color.ToneCurveEvaluator
import com.veryinterestingcam.app.model.ColorGradeParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSpacesAndToneCurveTest {

    @Test
    fun srgbLinearRoundTripIsExact() {
        for (i in 0..100) {
            val v = i / 100f
            val rt = ColorSpaces.linearToSrgb(ColorSpaces.srgbToLinear(v))
            assertEquals("Failed at $v", v, rt, 1e-4f)
        }
    }

    @Test
    fun oklabRoundTripPreservesColors() {
        val samples = arrayOf(
            floatArrayOf(0.0f, 0.0f, 0.0f),
            floatArrayOf(1.0f, 1.0f, 1.0f),
            floatArrayOf(0.5f, 0.5f, 0.5f),
            floatArrayOf(0.85f, 0.32f, 0.19f),
            floatArrayOf(0.18f, 0.62f, 0.74f),
            floatArrayOf(0.45f, 0.78f, 0.25f)
        )
        val lab = FloatArray(3)
        val rgb = FloatArray(3)
        for (s in samples) {
            ColorSpaces.srgbToOklab(s[0], s[1], s[2], lab)
            ColorSpaces.oklabToSrgb(lab[0], lab[1], lab[2], rgb)
            assertEquals(s[0], rgb[0], 1e-3f)
            assertEquals(s[1], rgb[1], 1e-3f)
            assertEquals(s[2], rgb[2], 1e-3f)
        }
    }

    @Test
    fun hslRoundTripPreservesChromaticColors() {
        val hsl = FloatArray(3)
        val rgb = FloatArray(3)
        val inputs = arrayOf(
            floatArrayOf(0.9f, 0.2f, 0.15f),
            floatArrayOf(0.2f, 0.8f, 0.35f),
            floatArrayOf(0.1f, 0.4f, 0.9f),
            floatArrayOf(0.7f, 0.7f, 0.7f)
        )
        for (s in inputs) {
            ColorSpaces.rgbToHsl(s[0], s[1], s[2], hsl)
            ColorSpaces.hslToRgb(hsl[0], hsl[1], hsl[2], rgb)
            assertEquals(s[0], rgb[0], 1e-3f)
            assertEquals(s[1], rgb[1], 1e-3f)
            assertEquals(s[2], rgb[2], 1e-3f)
        }
    }

    @Test
    fun neutralToneCurveIsIdentityAndFadeLiftsBlacks() {
        val neutral = ColorGradeParams()
        for (i in 0..20) {
            val x = i / 20f
            assertEquals(x, ToneCurveEvaluator.evaluateParametricTone(x, neutral), 1e-4f)
        }

        val faded = ColorGradeParams(fade = 0.18f)
        assertTrue(ToneCurveEvaluator.evaluateParametricTone(0f, faded) >= 0.17f)
        assertTrue(ToneCurveEvaluator.evaluateParametricTone(1f, faded) > 0.95f)
    }

    @Test
    fun monotoneCurveNeverOvershoots() {
        val xs = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1.0f)
        val ys = floatArrayOf(0.05f, 0.12f, 0.52f, 0.89f, 0.96f)
        val curve = MonotoneCurve(xs, ys)
        var prev = -1f
        for (i in 0..100) {
            val y = curve.evaluate(i / 100f)
            assertTrue("Non-monotone drop at $i: $prev -> $y", y + 1e-5f >= prev)
            prev = y
        }
    }
}
