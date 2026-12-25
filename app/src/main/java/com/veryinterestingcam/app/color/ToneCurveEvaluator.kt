package com.veryinterestingcam.app.color

import com.veryinterestingcam.app.model.ColorGradeParams
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Fritsch-Carlson monotone cubic Hermite spline guaranteeing smooth, non-overshooting tone curves.
 */
class MonotoneCurve(
    val xs: FloatArray,
    val ys: FloatArray
) {
    private val tangents: FloatArray

    init {
        require(xs.size >= 2 && xs.size == ys.size) { "Curve requires at least 2 matching knots" }
        val n = xs.size
        val d = FloatArray(n - 1)
        val m = FloatArray(n)

        for (i in 0 until n - 1) {
            val dx = max(xs[i + 1] - xs[i], 1e-6f)
            d[i] = (ys[i + 1] - ys[i]) / dx
        }

        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) * 0.5f
        }

        // Fritsch-Carlson monotonicity clamp
        for (i in 0 until n - 1) {
            if (abs(d[i]) < 1e-6f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val a = m[i] / d[i]
                val b = m[i + 1] / d[i]
                val s = a * a + b * b
                if (s > 9f) {
                    val tau = 3f / sqrt(s)
                    m[i] = tau * a * d[i]
                    m[i + 1] = tau * b * d[i]
                }
            }
        }
        tangents = m
    }

    fun evaluate(xIn: Float): Float {
        val n = xs.size
        val x = xIn.coerceIn(xs[0], xs[n - 1])
        var lo = 0
        var hi = n - 2
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (x < xs[mid]) {
                hi = mid - 1
            } else if (x > xs[mid + 1]) {
                lo = mid + 1
            } else {
                val h = max(xs[mid + 1] - xs[mid], 1e-6f)
                val t = ((x - xs[mid]) / h).coerceIn(0f, 1f)
                val t2 = t * t
                val t3 = t2 * t
                val h00 = 2f * t3 - 3f * t2 + 1f
                val h10 = t3 - 2f * t2 + t
                val h01 = -2f * t3 + 3f * t2
                val h11 = t3 - t2
                return (h00 * ys[mid] + h10 * h * tangents[mid] + h01 * ys[mid + 1] + h11 * h * tangents[mid + 1])
                    .coerceIn(0f, 1f)
            }
        }
        return ys[if (x <= xs[0]) 0 else n - 1].coerceIn(0f, 1f)
    }

    companion object {
        fun identity(): MonotoneCurve = MonotoneCurve(floatArrayOf(0f, 1f), floatArrayOf(0f, 1f))
    }
}

/**
 * Shared parametric tone curve evaluation matching the OpenGL ES 3.0 shader formula verbatim.
 */
object ToneCurveEvaluator {

    /**
     * Exact parametric tone operator shared by CPU LUT generation, preview curve UI, and GLSL shader.
     */
    fun evaluateParametricTone(xIn: Float, grade: ColorGradeParams): Float {
        var x = xIn.coerceIn(0f, 1f)

        // Blacks & Whites pivot shaping
        val blackShift = grade.blacks * 0.14f
        val whiteShift = grade.whites * 0.14f
        val denom = max(1f - whiteShift - (-blackShift), 0.2f)
        x = ((x + blackShift) / denom).coerceIn(0f, 1f)

        // Shadows lift/crush (peaks around x = 0.22)
        val shadowMask = (1f - x) * (1f - x)
        x = (x + grade.shadows * 0.26f * shadowMask * x * 3.0f).coerceIn(0f, 1f)

        // Highlights recovery/boost (peaks around x = 0.78)
        val highlightMask = x * x
        x = (x + grade.highlights * 0.24f * highlightMask * (1f - x) * 3.0f).coerceIn(0f, 1f)

        // S-curve contrast around mid-gray 0.5
        if (grade.contrast >= 0f) {
            val k = 1f + grade.contrast * 1.45f
            val lo = 0.5f * (2f * x).coerceIn(0f, 1f).pow(k)
            val hi = 1f - 0.5f * (2f * (1f - x)).coerceIn(0f, 1f).pow(k)
            x = if (x < 0.5f) lo else hi
        } else {
            val soft = -grade.contrast * 0.55f
            x = ColorSpaces.lerp(x, 0.5f + (x - 0.5f) * (1f - soft), 1f)
        }

        // Subtle matte fade lifts the black floor while preserving white peak
        if (grade.fade > 0f) {
            x = grade.fade + x * (1f - grade.fade * 0.92f)
        }

        return x.coerceIn(0f, 1f)
    }

    fun buildToneCurve(grade: ColorGradeParams, knots: Int = 9): MonotoneCurve {
        val xs = FloatArray(knots) { i -> i.toFloat() / (knots - 1) }
        val ys = FloatArray(knots) { i -> evaluateParametricTone(xs[i], grade) }
        return MonotoneCurve(xs, ys)
    }

    fun sampleCurvePreview(grade: ColorGradeParams, samples: Int = 32): List<Float> {
        return List(samples) { i ->
            val x = i.toFloat() / (samples - 1)
            evaluateParametricTone(x, grade)
        }
    }

    /**
     * Fits a strictly non-decreasing residual curve mapping predicted values [0,1] -> actual target values [0,1].
     */
    fun fitMonotoneChannelCurve(predicted: FloatArray, actual: FloatArray, knotCount: Int = 12): MonotoneCurve {
        val n = min(predicted.size, actual.size)
        if (n < 16) return MonotoneCurve.identity()

        val sumY = DoubleArray(knotCount)
        val count = IntArray(knotCount)

        for (i in 0 until n) {
            val p = predicted[i].coerceIn(0f, 1f)
            val a = actual[i].coerceIn(0f, 1f)
            val bin = min(knotCount - 1, (p * (knotCount - 1) + 0.5f).toInt())
            sumY[bin] += a.toDouble()
            count[bin]++
        }

        val xs = FloatArray(knotCount) { i -> i.toFloat() / (knotCount - 1) }
        val ys = FloatArray(knotCount) { i ->
            if (count[i] >= 3) (sumY[i] / count[i]).toFloat() else xs[i]
        }

        // Fill sparse bins by linear interpolation from neighboring populated bins
        val populated = BooleanArray(knotCount) { i -> count[i] >= 3 }
        for (i in 0 until knotCount) {
            if (!populated[i]) {
                var left = i - 1
                while (left >= 0 && !populated[left]) left--
                var right = i + 1
                while (right < knotCount && !populated[right]) right++
                ys[i] = when {
                    left >= 0 && right < knotCount -> {
                        val t = (i - left).toFloat() / (right - left)
                        ColorSpaces.lerp(ys[left], ys[right], t)
                    }
                    left >= 0 -> (ys[left] + (xs[i] - xs[left])).coerceIn(0f, 1f)
                    right < knotCount -> (ys[right] - (xs[right] - xs[i])).coerceIn(0f, 1f)
                    else -> xs[i]
                }
            }
        }

        // Enforce gentle monotonicity (avoid wild inversions from noisy scenes)
        for (i in 1 until knotCount) {
            if (ys[i] < ys[i - 1]) ys[i] = ys[i - 1]
        }
        return MonotoneCurve(xs, ys)
    }
}
