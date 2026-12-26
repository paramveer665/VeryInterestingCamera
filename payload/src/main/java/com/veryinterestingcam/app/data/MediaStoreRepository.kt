package com.veryinterestingcam.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.veryinterestingcam.app.imaging.CapturedExifMetadata
import com.veryinterestingcam.app.model.CapturedPhotoItem
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves burned-in JPEGs straight to DCIM/VeryInterestingCam with EXIF preset metadata
 * and queries recent captures for the tactile Film Roll screen.
 */
object MediaStoreRepository {

    private const val ALBUM_FOLDER = "VeryInterestingCam"
    private const val RELATIVE_PATH_VALUE = "DCIM/$ALBUM_FOLDER"

    fun saveBurnedInJpeg(
        context: Context,
        bitmap: Bitmap,
        presetName: String,
        dateTakenMs: Long = System.currentTimeMillis(),
        jpegQuality: Int = 95,
        opticalExif: CapturedExifMetadata? = null,
        processingNote: String? = null
    ): CapturedPhotoItem {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(dateTakenMs))
        val safePreset = presetName.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "LOOK" }
        val fileName = "VICAM_${stamp}_${safePreset}.jpg"
        val description = buildString {
            append("Shot with VeryInteresting Camera · Preset: ").append(presetName)
            if (!processingNote.isNullOrBlank()) {
                append(" · ").append(processingNote)
            }
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.DATE_TAKEN, dateTakenMs)
            put(MediaStore.Images.Media.DATE_ADDED, dateTakenMs / 1000L)
            put(MediaStore.Images.Media.DESCRIPTION, description)
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH_VALUE)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                    ALBUM_FOLDER
                )
                dir.mkdirs()
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, File(dir, fileName).absolutePath)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore failed to allocate URI for $fileName")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)) {
                    throw IllegalStateException("JPEG compression failed")
                }
            } ?: throw IllegalStateException("Could not open MediaStore output stream")

            // Write full optical camera EXIF + VeryInteresting Camera preset recipe directly into the JPEG header
            try {
                resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    ExifInterface(pfd.fileDescriptor).apply {
                        opticalExif?.let { meta ->
                            meta.make?.let { setAttribute(ExifInterface.TAG_MAKE, it) }
                            meta.model?.let { setAttribute(ExifInterface.TAG_MODEL, it) }
                            meta.fNumber?.let { setAttribute(ExifInterface.TAG_F_NUMBER, it) }
                            meta.exposureTime?.let { setAttribute(ExifInterface.TAG_EXPOSURE_TIME, it) }
                            meta.iso?.let { setAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS, it) }
                            meta.focalLength?.let { setAttribute(ExifInterface.TAG_FOCAL_LENGTH, it) }
                            meta.focalLength35mm?.let { setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, it) }
                            meta.whiteBalance?.let { setAttribute(ExifInterface.TAG_WHITE_BALANCE, it) }
                            meta.flash?.let { setAttribute(ExifInterface.TAG_FLASH, it) }
                            meta.dateTimeOriginal?.let { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, it) }
                            meta.exposureBias?.let { setAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE, it) }
                            meta.gpsLatitude?.let { setAttribute(ExifInterface.TAG_GPS_LATITUDE, it) }
                            meta.gpsLatitudeRef?.let { setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, it) }
                            meta.gpsLongitude?.let { setAttribute(ExifInterface.TAG_GPS_LONGITUDE, it) }
                            meta.gpsLongitudeRef?.let { setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, it) }
                        }
                        setAttribute(ExifInterface.TAG_USER_COMMENT, description)
                        setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description)
                        setAttribute(ExifInterface.TAG_SOFTWARE, "VeryInteresting Camera 1.0.0")
                        saveAttributes()
                    }
                }
            } catch (_: Throwable) {
                // Non-fatal metadata write
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }

        return CapturedPhotoItem(
            contentUri = uri.toString(),
            displayName = fileName,
            dateTakenMs = dateTakenMs,
            width = bitmap.width,
            height = bitmap.height,
            presetName = presetName
        )
    }

    fun loadRecentShots(context: Context, limit: Int = 60): List<CapturedPhotoItem> {
        val result = ArrayList<CapturedPhotoItem>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DESCRIPTION
        )
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
        }
        val args = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf("%$ALBUM_FOLDER%")
        } else {
            arrayOf("VICAM_%")
        }

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val wIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val descIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DESCRIPTION)

                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(idIdx)
                    val name = cursor.getString(nameIdx) ?: "VICAM.jpg"
                    val date = cursor.getLong(dateIdx)
                    val w = cursor.getInt(wIdx)
                    val h = cursor.getInt(hIdx)
                    val desc = cursor.getString(descIdx)
                    val presetName = parsePresetFromMetadata(desc, name)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        CapturedPhotoItem(
                            contentUri = uri.toString(),
                            displayName = name,
                            dateTakenMs = date,
                            width = w,
                            height = h,
                            presetName = presetName
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            // Return whatever we collected
        }
        return result
    }

    fun deleteShot(context: Context, contentUri: String): Boolean {
        return try {
            context.contentResolver.delete(Uri.parse(contentUri), null, null) > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun saveRawDng(
        context: Context,
        dngBytes: ByteArray,
        presetName: String,
        dateTakenMs: Long = System.currentTimeMillis()
    ): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(dateTakenMs))
        val safePreset = presetName.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "RAW" }
        val fileName = "VICAM_${stamp}_${safePreset}.dng"

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.Images.Media.DATE_TAKEN, dateTakenMs)
            put(MediaStore.Images.Media.DATE_ADDED, dateTakenMs / 1000L)
            put(MediaStore.Images.Media.DESCRIPTION, "RAW DNG · VeryInteresting Camera Preset: $presetName")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH_VALUE)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                    ALBUM_FOLDER
                )
                dir.mkdirs()
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, File(dir, fileName).absolutePath)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore failed to allocate DNG URI for $fileName")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(dngBytes)
            } ?: throw IllegalStateException("Could not open DNG output stream")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
        return fileName
    }

    fun saveCleanMasterJpeg(
        context: Context,
        bitmap: Bitmap,
        dateTakenMs: Long = System.currentTimeMillis(),
        opticalExif: CapturedExifMetadata? = null
    ): CapturedPhotoItem {
        return saveBurnedInJpeg(
            context = context,
            bitmap = bitmap,
            presetName = "MASTER",
            dateTakenMs = dateTakenMs,
            jpegQuality = 97,
            opticalExif = opticalExif,
            processingNote = "UNGRADED MASTER"
        )
    }

    fun writeCacheShareFile(context: Context, fileName: String, content: String): File {
        val dir = File(context.cacheDir, "exports")
        dir.mkdirs()
        val file = File(dir, fileName)
        FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }
        return file
    }

    private fun parsePresetFromMetadata(description: String?, fileName: String): String? {
        if (!description.isNullOrBlank() && description.contains("Preset:")) {
            return description.substringAfter("Preset:").trim().ifEmpty { null }
        }
        val match = Regex("VICAM_\\d{8}_\\d{6}_\\d{3}_(.+)\\.jpg", RegexOption.IGNORE_CASE).find(fileName)
        return match?.groupValues?.getOrNull(1)?.replace('_', ' ')
    }
}
