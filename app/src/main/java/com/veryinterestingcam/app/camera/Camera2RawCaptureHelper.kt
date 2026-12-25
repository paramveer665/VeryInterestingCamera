package com.veryinterestingcam.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Synchronized Camera2 RAW_SENSOR (.dng) + JPEG still capture helper.
 * Compiles cleanly against android.jar (API 26–35) with zero experimental CameraX RAW dependencies.
 */
object Camera2RawCaptureHelper {

    data class RawAndJpegPayload(
        val jpegBytes: ByteArray,
        val dngBytes: ByteArray?,
        val rotationDegrees: Int
    )

    fun supportsRawCapture(context: Context, cameraId: String): Boolean {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
            val chars = manager.getCameraCharacteristics(cameraId)
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: return false
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun captureSynchronized(
        context: Context,
        cameraId: String,
        rotationDegrees: Int,
        timeoutSeconds: Long = 10L
    ): RawAndJpegPayload {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: throw IllegalStateException("CameraManager unavailable")
        val chars = manager.getCameraCharacteristics(cameraId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: throw IllegalStateException("No stream configuration map")

        val rawSize = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: throw IllegalStateException("RAW_SENSOR output not available on camera $cameraId")
        val jpegSize = map.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: throw IllegalStateException("JPEG output not available on camera $cameraId")

        val thread = HandlerThread("vicam_raw_capture").apply { start() }
        val handler = Handler(thread.looper)

        var cameraDevice: CameraDevice? = null
        var rawReader: ImageReader? = null
        var jpegReader: ImageReader? = null
        var rawImageRef: AtomicReference<Image?> = AtomicReference(null)
        var jpegBytesRef: AtomicReference<ByteArray?> = AtomicReference(null)
        var resultRef: AtomicReference<TotalCaptureResult?> = AtomicReference(null)
        val errorRef = AtomicReference<Throwable?>(null)

        try {
            val openLatch = CountDownLatch(1)
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDevice = camera
                        openLatch.countDown()
                    }
                    override fun onDisconnected(camera: CameraDevice) {
                        errorRef.compareAndSet(null, IllegalStateException("Camera disconnected during RAW capture"))
                        openLatch.countDown()
                    }
                    override fun onError(camera: CameraDevice, error: Int) {
                        errorRef.compareAndSet(null, IllegalStateException("Camera2 open error $error"))
                        openLatch.countDown()
                    }
                },
                handler
            )
            if (!openLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timed out opening camera $cameraId for RAW capture")
            }
            errorRef.get()?.let { throw it }
            val dev = cameraDevice ?: throw IllegalStateException("Null CameraDevice")

            val doneLatch = CountDownLatch(3) // JPEG + RAW + TotalCaptureResult
            rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 1).apply {
                setOnImageAvailableListener({ reader ->
                    try {
                        val img = reader.acquireNextImage()
                        val prev = rawImageRef.getAndSet(img)
                        prev?.close()
                    } catch (t: Throwable) {
                        errorRef.compareAndSet(null, t)
                    } finally {
                        doneLatch.countDown()
                    }
                }, handler)
            }
            jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 1).apply {
                setOnImageAvailableListener({ reader ->
                    try {
                        reader.acquireNextImage()?.use { img ->
                            val buf = img.planes[0].buffer
                            val bytes = ByteArray(buf.remaining())
                            buf.get(bytes)
                            jpegBytesRef.set(bytes)
                        }
                    } catch (t: Throwable) {
                        errorRef.compareAndSet(null, t)
                    } finally {
                        doneLatch.countDown()
                    }
                }, handler)
            }

            val sessionLatch = CountDownLatch(1)
            val sessionRef = AtomicReference<CameraCaptureSession?>(null)
            @Suppress("DEPRECATION")
            dev.createCaptureSession(
                listOf(jpegReader.surface, rawReader.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        sessionRef.set(session)
                        sessionLatch.countDown()
                    }
                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        errorRef.compareAndSet(null, IllegalStateException("RAW capture session configure failed"))
                        sessionLatch.countDown()
                    }
                },
                handler
            )
            if (!sessionLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timed out configuring RAW capture session")
            }
            errorRef.get()?.let { throw it }
            val session = sessionRef.get() ?: throw IllegalStateException("Null capture session")

            val req = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(jpegReader.surface)
                addTarget(rawReader.surface)
                set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)
                set(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY)
                set(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
                set(CaptureRequest.JPEG_ORIENTATION, rotationDegrees)
                set(CaptureRequest.JPEG_QUALITY, 98.toByte())
            }.build()

            session.capture(
                req,
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        resultRef.set(result)
                        doneLatch.countDown()
                    }
                },
                handler
            )

            if (!doneLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timed out waiting for RAW+JPEG frame")
            }
            val jpegBytes = jpegBytesRef.get() ?: throw IllegalStateException("No JPEG frame returned")
            val rawImg = rawImageRef.get()
            val totalResult = resultRef.get()

            val dngBytes = if (rawImg != null && totalResult != null) {
                try {
                    val out = ByteArrayOutputStream(rawSize.width * rawSize.height * 2)
                    DngCreator(chars, totalResult).use { creator ->
                        creator.setDescription("Captured with VeryInteresting Camera RAW+Burn-In")
                        creator.writeImage(out, rawImg)
                    }
                    out.toByteArray()
                } finally {
                    rawImg.close()
                    rawImageRef.set(null)
                }
            } else {
                rawImg?.close()
                rawImageRef.set(null)
                null
            }

            return RawAndJpegPayload(
                jpegBytes = jpegBytes,
                dngBytes = dngBytes,
                rotationDegrees = rotationDegrees
            )
        } finally {
            rawImageRef.getAndSet(null)?.close()
            try { rawReader?.close() } catch (_: Throwable) {}
            try { jpegReader?.close() } catch (_: Throwable) {}
            try { cameraDevice?.close() } catch (_: Throwable) {}
            thread.quitSafely()
        }
    }
}
