package com.notboringcam.app.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.notboringcam.app.gl.CameraGlRenderer
import com.notboringcam.app.model.FlashModeOption
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Manages CameraX lifecycle binding, routing Preview directly into CameraGlRenderer's SurfaceTexture
 * and exposing full-resolution ImageCapture + exposure/zoom/flash/tap-to-focus controls.
 */
class CameraController(
    private val context: Context,
    private val glRenderer: CameraGlRenderer,
    private val onCapabilitiesChanged: (minZoom: Float, maxZoom: Float, hasFlash: Boolean, supportsHardwareEv: Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var currentPreview: Preview? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var lifecycleOwner: LifecycleOwner? = null

    var isFrontCamera: Boolean = false
        private set
    private var flashOption: FlashModeOption = FlashModeOption.OFF

    fun onSurfaceTextureAvailable(owner: LifecycleOwner, st: SurfaceTexture) {
        surfaceTexture = st
        lifecycleOwner = owner
        bindCamera(owner, st)
    }

    fun rebindIfReady(owner: LifecycleOwner) {
        lifecycleOwner = owner
        val st = surfaceTexture ?: return
        bindCamera(owner, st)
    }

    private fun bindCamera(owner: LifecycleOwner, st: SurfaceTexture) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                val selector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder()
                    .build()
                    .also { p ->
                        p.setSurfaceProvider(mainExecutor) { request ->
                            val res = request.resolution
                            st.setDefaultBufferSize(res.width, res.height)
                            glRenderer.bufferWidth = res.width
                            glRenderer.bufferHeight = res.height
                            glRenderer.isFrontCamera = isFrontCamera
                            val surface = Surface(st)
                            request.provideSurface(surface, mainExecutor) {
                                surface.release()
                            }
                        }
                    }

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(mapFlashMode(flashOption))
                    .build()

                provider.unbindAll()
                val camera = provider.bindToLifecycle(owner, selector, preview, capture)
                activeCamera = camera
                currentPreview = preview
                imageCapture = capture

                camera.cameraControl.enableTorch(flashOption == FlashModeOption.TORCH)

                val zoomState = camera.cameraInfo.zoomState.value
                val minZ = zoomState?.minZoomRatio ?: 1.0f
                val maxZ = zoomState?.maxZoomRatio ?: 5.0f
                val supportsEv = camera.cameraInfo.exposureState.isExposureCompensationSupported
                onCapabilitiesChanged(minZ, maxZ, camera.cameraInfo.hasFlashUnit(), supportsEv)
            } catch (t: Throwable) {
                onError("Camera bind failed: ${t.message ?: "unknown error"}")
            }
        }, mainExecutor)
    }

    fun switchCamera() {
        isFrontCamera = !isFrontCamera
        glRenderer.isFrontCamera = isFrontCamera
        val owner = lifecycleOwner ?: return
        val st = surfaceTexture ?: return
        bindCamera(owner, st)
    }

    fun setFlashMode(mode: FlashModeOption) {
        flashOption = mode
        imageCapture?.flashMode = mapFlashMode(mode)
        activeCamera?.cameraControl?.enableTorch(mode == FlashModeOption.TORCH)
    }

    fun setZoomRatio(ratio: Float) {
        val camera = activeCamera ?: return
        val zoom = camera.cameraInfo.zoomState.value
        val clamped = ratio.coerceIn(zoom?.minZoomRatio ?: 1.0f, zoom?.maxZoomRatio ?: 8.0f)
        camera.cameraControl.setZoomRatio(clamped)
    }

    fun setExposureEv(ev: Float) {
        val camera = activeCamera ?: return
        val expState = camera.cameraInfo.exposureState
        if (!expState.isExposureCompensationSupported) return
        val step = expState.exposureCompensationStep.toFloat().coerceAtLeast(0.05f)
        val range = expState.exposureCompensationRange
        val idx = (ev / step).roundToInt().coerceIn(range.lower, range.upper)
        camera.cameraControl.setExposureCompensationIndex(idx)
    }

    fun focusAtPoint(normX: Float, normY: Float) {
        val camera = activeCamera ?: return
        val factory = SurfaceOrientedMeteringPointFactory(1f, 1f)
        val point = factory.createPoint(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    /**
     * Captures a raw JPEG frame from CameraX for direct OpenGL ES 3.0 burn-in.
     * Always closes ImageProxy inside finally/use to prevent stalls.
     */
    fun captureStillJpeg(
        onCaptured: (jpegBytes: ByteArray, rotationDegrees: Int, mirrored: Boolean) -> Unit,
        onCaptureError: (Throwable) -> Unit
    ) {
        val capture = imageCapture ?: run {
            onCaptureError(IllegalStateException("Camera not ready"))
            return
        }
        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        val rotation = image.imageInfo.rotationDegrees
                        onCaptured(bytes, rotation, isFrontCamera)
                    } catch (t: Throwable) {
                        onCaptureError(t)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onCaptureError(exception)
                }
            }
        )
    }

    fun shutdown() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Throwable) {
        }
        captureExecutor.shutdown()
    }

    private fun mapFlashMode(option: FlashModeOption): Int = when (option) {
        FlashModeOption.OFF, FlashModeOption.TORCH -> ImageCapture.FLASH_MODE_OFF
        FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
    }
}
