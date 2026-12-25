package com.veryinterestingcam.app.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import com.veryinterestingcam.app.color.RgbImage
import com.veryinterestingcam.app.model.FrameStyle
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Optical camera metadata extracted from the original sensor JPEG before Bitmap decoding.
 */
data class CapturedExifMetadata(
    val make: String? = null,
    val model: String? = null,
    val fNumber: String? = null,
    val exposureTime: String? = null,
    val iso: String? = null,
    val focalLength: String? = null,
    val focalLength35mm: String? = null,
    val whiteBalance: String? = null,
    val flash: String? = null,
    val dateTimeOriginal: String? = null,
    val exposureBias: String? = null,
    val gpsLatitude: String? = null,
    val gpsLatitudeRef: String? = null,
    val gpsLongitude: String? = null,
    val gpsLongitudeRef: String? = null
)

/**
 * Android Bitmap / URI <-> pure-Kotlin RgbImage bridge, EXIF orientation handling,
 * and direct pixel burn-in for optional print borders & quartz vintage date stamps.
 */
object BitmapImageAdapter {

    fun extractOpticalExif(jpegBytes: ByteArray): CapturedExifMetadata {
        return try {
            val exif = ExifInterface(ByteArrayInputStream(jpegBytes))
            CapturedExifMetadata(
                make = exif.getAttribute(ExifInterface.TAG_MAKE),
                model = exif.getAttribute(ExifInterface.TAG_MODEL),
                fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
                exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
                iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
                focalLength35mm = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM),
                whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE),
                flash = exif.getAttribute(ExifInterface.TAG_FLASH),
                dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                exposureBias = exif.getAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE),
                gpsLatitude = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
                gpsLatitudeRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF),
                gpsLongitude = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE),
                gpsLongitudeRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF)
            )
        } catch (_: Throwable) {
            CapturedExifMetadata()
        }
    }

    fun decodeRgbImageFromUri(context: Context, uri: Uri, maxDimension: Int = 256): RgbImage {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            try {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Throwable) {
                ExifInterface.ORIENTATION_NORMAL
            }
        } ?: ExifInterface.ORIENTATION_NORMAL

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val origW = bounds.outWidth.coerceAtLeast(1)
        val origH = bounds.outHeight.coerceAtLeast(1)

        var sampleSize = 1
        val targetBound = maxDimension * 2
        while (origW / (sampleSize * 2) >= targetBound && origH / (sampleSize * 2) >= targetBound) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalArgumentException("Unable to decode image from $uri")

        val upright = applyExifOrientation(decoded, orientation)
        val rgb = bitmapToRgbImage(upright, maxDim = maxDimension)
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
        return rgb
    }

    fun decodeThumbnailFromUri(context: Context, uri: Uri, maxDimension: Int = 360): Bitmap? {
        return try {
            val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                try {
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } catch (_: Throwable) {
                    ExifInterface.ORIENTATION_NORMAL
                }
            } ?: ExifInterface.ORIENTATION_NORMAL

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= maxDimension &&
                bounds.outHeight / (sampleSize * 2) >= maxDimension
            ) {
                sampleSize *= 2
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                )
            } ?: return null
            val upright = applyExifOrientation(decoded, orientation)
            if (upright !== decoded) decoded.recycle()
            upright
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeCapturedJpeg(jpegBytes: ByteArray, fallbackRotationDeg: Int, mirrorHorizontal: Boolean): Bitmap {
        val exifOrientation = try {
            ExifInterface(ByteArrayInputStream(jpegBytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED
            )
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_UNDEFINED
        }

        val raw = BitmapFactory.decodeByteArray(
            jpegBytes,
            0,
            jpegBytes.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        ) ?: throw IllegalStateException("Failed to decode captured JPEG")

        val rotationDeg = when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            ExifInterface.ORIENTATION_NORMAL -> 0
            else -> fallbackRotationDeg
        }
        val rotated = rotateAndMirrorBitmap(raw, rotationDeg, mirrorHorizontal)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    fun rotateAndMirrorBitmap(bitmap: Bitmap, rotationDegrees: Int, mirrorHorizontal: Boolean): Bitmap {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot == 0 && !mirrorHorizontal) return bitmap
        val matrix = Matrix().apply {
            postRotate(normRot.toFloat())
            if (mirrorHorizontal) {
                postScale(-1f, 1f)
            }
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun bitmapToRgbImage(bitmap: Bitmap, maxDim: Int = Int.MAX_VALUE): RgbImage {
        val src = if (max(bitmap.width, bitmap.height) > maxDim) {
            val scale = maxDim.toFloat() / max(bitmap.width, bitmap.height).toFloat()
            val nw = max(1, (bitmap.width * scale).roundToInt())
            val nh = max(1, (bitmap.height * scale).roundToInt())
            Bitmap.createScaledBitmap(bitmap, nw, nh, true)
        } else {
            bitmap
        }
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        if (src !== bitmap) src.recycle()

        val rgb = FloatArray(w * h * 3)
        var ptr = 0
        for (px in pixels) {
            rgb[ptr++] = ((px shr 16) and 0xFF) / 255f
            rgb[ptr++] = ((px shr 8) and 0xFF) / 255f
            rgb[ptr++] = (px and 0xFF) / 255f
        }
        return RgbImage(w, h, rgb)
    }

    fun rgbImageToBitmap(image: RgbImage): Bitmap {
        val w = image.width
        val h = image.height
        val pixels = IntArray(w * h)
        var ptr = 0
        for (i in pixels.indices) {
            val r = (image.rgb[ptr++].coerceIn(0f, 1f) * 255f).roundToInt()
            val g = (image.rgb[ptr++].coerceIn(0f, 1f) * 255f).roundToInt()
            val b = (image.rgb[ptr++].coerceIn(0f, 1f) * 255f).roundToInt()
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Burns optional print border & quartz amber-orange date stamp directly into the final JPEG pixels.
     */
    fun applyFrameAndDateStamp(
        source: Bitmap,
        frameStyle: FrameStyle,
        burnDateStamp: Boolean,
        presetName: String,
        timestampMs: Long
    ): Bitmap {
        if (frameStyle == FrameStyle.NONE && !burnDateStamp) return source

        val srcW = source.width
        val srcH = source.height
        val shortEdge = min(srcW, srcH).toFloat()

        // First stamp date inside the photo area (authentic in-camera quartz back behavior)
        val working = if (source.isMutable && frameStyle == FrameStyle.NONE) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        if (burnDateStamp) {
            val stampCanvas = Canvas(working)
            val dateText = SimpleDateFormat("''yy MM dd", Locale.US).format(Date(timestampMs))
            val textSize = (shortEdge * 0.042f).coerceIn(18f, 160f)
            val marginX = shortEdge * 0.055f
            val marginY = shortEdge * 0.048f

            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 255, 76, 18)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                this.textSize = textSize
                letterSpacing = 0.08f
                maskFilter = BlurMaskFilter((textSize * 0.22f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 164, 52)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                this.textSize = textSize
                letterSpacing = 0.08f
            }

            val bounds = Rect()
            corePaint.getTextBounds(dateText, 0, dateText.length, bounds)
            val x = srcW - marginX - bounds.width()
            val y = srcH - marginY
            stampCanvas.drawText(dateText, x, y, glowPaint)
            stampCanvas.drawText(dateText, x, y, corePaint)
        }

        if (frameStyle == FrameStyle.NONE) {
            return working
        }

        val padSide: Int
        val padTop: Int
        val padBottom: Int
        val bgColor: Int
        val labelColor: Int

        when (frameStyle) {
            FrameStyle.THIN_WHITE -> {
                padSide = (shortEdge * 0.04f).roundToInt().coerceAtLeast(12)
                padTop = padSide
                padBottom = padSide
                bgColor = Color.rgb(245, 243, 238)
                labelColor = Color.rgb(110, 108, 102)
            }
            FrameStyle.INSTANT_MATTE -> {
                padSide = (shortEdge * 0.065f).roundToInt().coerceAtLeast(20)
                padTop = padSide
                padBottom = (shortEdge * 0.22f).roundToInt().coerceAtLeast(64)
                bgColor = Color.rgb(242, 239, 232)
                labelColor = Color.rgb(68, 66, 60)
            }
            FrameStyle.FILM_BORDER -> {
                padSide = (shortEdge * 0.045f).roundToInt().coerceAtLeast(14)
                padTop = (shortEdge * 0.075f).roundToInt().coerceAtLeast(24)
                padBottom = (shortEdge * 0.075f).roundToInt().coerceAtLeast(24)
                bgColor = Color.rgb(14, 14, 16)
                labelColor = Color.rgb(218, 152, 62)
            }
            FrameStyle.NONE -> {
                return working
            }
        }

        val outW = srcW + padSide * 2
        val outH = srcH + padTop + padBottom
        val framed = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(framed)
        canvas.drawColor(bgColor)
        canvas.drawBitmap(working, padSide.toFloat(), padTop.toFloat(), null)

        if (frameStyle == FrameStyle.INSTANT_MATTE) {
            val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = labelColor
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                textSize = (shortEdge * 0.032f).coerceIn(14f, 92f)
                letterSpacing = 0.14f
                textAlign = Paint.Align.CENTER
            }
            val caption = "VI·CAM · ${presetName.uppercase(Locale.US)}"
            canvas.drawText(caption, outW * 0.5f, outH - padBottom * 0.42f, captionPaint)
        } else if (frameStyle == FrameStyle.FILM_BORDER) {
            // Classic film rebate sprocket marks & stock text
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = labelColor
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = (padTop * 0.38f).coerceIn(10f, 52f)
                letterSpacing = 0.18f
            }
            val topLabel = "VI·CAM  ${presetName.uppercase(Locale.US)}  400"
            canvas.drawText(topLabel, padSide.toFloat(), padTop * 0.62f, textPaint)
            val frameNum = "▸ 36A"
            val wLabel = textPaint.measureText(frameNum)
            canvas.drawText(frameNum, outW - padSide - wLabel, outH - padBottom * 0.36f, textPaint)
        }

        if (working !== source) working.recycle()
        return framed
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
