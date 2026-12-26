package com.veryinterestingcam.app.color

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin interleaved floating-point sRGB image buffer (R, G, B in [0, 1]).
 * Zero Android dependencies so all color analysis and LUT calibration run natively on JVM tests.
 */
class RgbImage(
    val width: Int,
    val height: Int,
    val rgb: FloatArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive: ${width}x${height}" }
        require(rgb.size == width * height * 3) {
            "Expected ${width * height * 3} floats, got ${rgb.size}"
        }
    }

    fun getR(x: Int, y: Int): Float = rgb[(y * width + x) * 3]
    fun getG(x: Int, y: Int): Float = rgb[(y * width + x) * 3 + 1]
    fun getB(x: Int, y: Int): Float = rgb[(y * width + x) * 3 + 2]

    fun setRgb(x: Int, y: Int, r: Float, g: Float, b: Float) {
        val idx = (y * width + x) * 3
        rgb[idx] = r.coerceIn(0f, 1f)
        rgb[idx + 1] = g.coerceIn(0f, 1f)
        rgb[idx + 2] = b.coerceIn(0f, 1f)
    }

    fun copy(): RgbImage = RgbImage(width, height, rgb.copyOf())

    /**
     * Bilinear resize keeping aspect ratio so max(newWidth, newHeight) <= maxDim.
     */
    fun resizedMaxDim(maxDim: Int): RgbImage {
        val longest = max(width, height)
        if (longest <= maxDim) return this
        val scale = maxDim.toFloat() / longest.toFloat()
        val newW = max(1, (width * scale).roundToInt())
        val newH = max(1, (height * scale).roundToInt())
        return resizeTo(newW, newH)
    }

    /**
     * Bilinear resize to exact target dimensions.
     */
    fun resizeTo(targetW: Int, targetH: Int): RgbImage {
        if (targetW == width && targetH == height) return copy()
        val out = FloatArray(targetW * targetH * 3)
        val xScale = width.toFloat() / targetW.toFloat()
        val yScale = height.toFloat() / targetH.toFloat()

        for (ty in 0 until targetH) {
            val sy = ((ty + 0.5f) * yScale - 0.5f).coerceIn(0f, (height - 1).toFloat())
            val y0 = floor(sy).toInt()
            val y1 = min(y0 + 1, height - 1)
            val fy = sy - y0
            val wy0 = 1f - fy

            for (tx in 0 until targetW) {
                val sx = ((tx + 0.5f) * xScale - 0.5f).coerceIn(0f, (width - 1).toFloat())
                val x0 = floor(sx).toInt()
                val x1 = min(x0 + 1, width - 1)
                val fx = sx - x0
                val wx0 = 1f - fx

                val i00 = (y0 * width + x0) * 3
                val i10 = (y0 * width + x1) * 3
                val i01 = (y1 * width + x0) * 3
                val i11 = (y1 * width + x1) * 3

                val w00 = wx0 * wy0
                val w10 = fx * wy0
                val w01 = wx0 * fy
                val w11 = fx * fy

                val oi = (ty * targetW + tx) * 3
                out[oi] = rgb[i00] * w00 + rgb[i10] * w10 + rgb[i01] * w01 + rgb[i11] * w11
                out[oi + 1] = rgb[i00 + 1] * w00 + rgb[i10 + 1] * w10 + rgb[i01 + 1] * w01 + rgb[i11 + 1] * w11
                out[oi + 2] = rgb[i00 + 2] * w00 + rgb[i10 + 2] * w10 + rgb[i01 + 2] * w01 + rgb[i11 + 2] * w11
            }
        }
        return RgbImage(targetW, targetH, out)
    }

    /**
     * Center-crop to match targetAspect (width / height) without stretching.
     */
    fun centerCropToAspect(targetAspect: Float): RgbImage {
        val currentAspect = width.toFloat() / height.toFloat()
        if (kotlin.math.abs(currentAspect - targetAspect) < 0.002f) return this

        val cropW: Int
        val cropH: Int
        if (currentAspect > targetAspect) {
            cropH = height
            cropW = max(1, min(width, (height * targetAspect).roundToInt()))
        } else {
            cropW = width
            cropH = max(1, min(height, (width / targetAspect).roundToInt()))
        }
        val offsetX = (width - cropW) / 2
        val offsetY = (height - cropH) / 2

        val out = FloatArray(cropW * cropH * 3)
        for (y in 0 until cropH) {
            val srcStart = ((y + offsetY) * width + offsetX) * 3
            val dstStart = y * cropW * 3
            rgb.copyInto(out, dstStart, srcStart, srcStart + cropW * 3)
        }
        return RgbImage(cropW, cropH, out)
    }

    companion object {
        fun fromGenerator(width: Int, height: Int, pixelFn: (x: Int, y: Int, out: FloatArray) -> Unit): RgbImage {
            val buf = FloatArray(width * height * 3)
            val tmp = FloatArray(3)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    pixelFn(x, y, tmp)
                    val i = (y * width + x) * 3
                    buf[i] = tmp[0].coerceIn(0f, 1f)
                    buf[i + 1] = tmp[1].coerceIn(0f, 1f)
                    buf[i + 2] = tmp[2].coerceIn(0f, 1f)
                }
            }
            return RgbImage(width, height, buf)
        }
    }
}
