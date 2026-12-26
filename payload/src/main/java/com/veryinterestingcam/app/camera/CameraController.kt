package com.veryinterestingcam.app.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.veryinterestingcam.app.color.LightMeterAnalyzer
import com.veryinterestingcam.app.color.LightMeterTelemetry
import com.veryinterestingcam.app.gl.CameraGlRenderer
import com.veryinterestingcam.app.model.FlashModeOption
import com.veryinterestingcam.app.model.PreProcessingMode
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Manages CameraX lifecycle binding with clean Camera2 ISP pre-processing,
 * AE/AWB lock, RAW_SENSOR (.dng) capture handoff, exposure/zoom/flash/tap-to-focus.
 */
@OptIn(markerClass = [ExperimentalCamera2Interop::class])
class CameraController(
    private val context: Context,
    private val glRenderer: CameraGlRenderer,
    private val onCapabilitiesChanged: (
        minZoom: Float,
        maxZoom: Float,
        hasFlash: Boolean,
        supportsHardwareEv: Boolean,
        supportsRawDng: Boolean
    ) -> Unit,
    private val onLightTelemetry: (LightMeterTelemetry) -> Unit = {},
    private val onError: (String) -> Unit
) {
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analyzerExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var activeCameraId: String? = null
    private var imageCapture: ImageCapture? = null
    private var currentPreview: Preview? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var lifecycleOwner: LifecycleOwner? = null

    @Volatile var histogramEnabled: Boolean = false
    @Volatile private var lastMeterMs: Long = 0L

    var isFrontCamera: Boolean = false
        private set
    var preProcessingMode: PreProcessingMode = PreProcessingMode.NATURAL_CLEAN
        private set
    private var flashOption: FlashModeOption = FlashModeOption.OFF
    private var aeAwbLocked: Boolean = false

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

    fun setPreProcessingMode(mode: PreProcessingMode) {
        if (preProcessingMode == mode) return
        preProcessingMode = mode
        val owner = lifecycleOwner ?: return
        val st = surfaceTexture ?: return
        bindCamera(owner, st)
    }

    private fun applyIspOptions(extender: Camera2Interop.Extender<*>, mode: PreProcessingMode) {
        when (mode) {
            PreProcessingMode.NATURAL_CLEAN -> {
                extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)
                extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            }
            PreProcessingMode.FLAT_PROTECT -> {
                extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)
                extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_FAST)
                extender.setCaptureRequestOption(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            }
            PreProcessingMode.STANDARD -> {
                extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
                extender.setCaptureRequestOption(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
            }
        }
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

                val previewBuilder = Preview.Builder()
                applyIspOptions(Camera2Interop.Extender(previewBuilder), preProcessingMode)
                val preview = previewBuilder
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

                val captureBuilder = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(mapFlashMode(flashOption))
                applyIspOptions(Camera2Interop.Extender(captureBuilder), preProcessingMode)
                val capture = captureBuilder.build()

                val analysisSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(160, 120),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(analysisSelector)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analyzerExecutor) { imageProxy ->
                            try {
                                val now = System.currentTimeMillis()
                                if (histogramEnabled && now - lastMeterMs >= 160L) {
                                    lastMeterMs = now
                                    val plane = imageProxy.planes[0]
                                    val buf = plane.buffer
                                    buf.rewind()
                                    val bytes = ByteArray(buf.remaining())
                                    buf.get(bytes)
                                    val telemetry = LightMeterAnalyzer.analyzeRgbaBuffer(
                                        bytes = bytes,
                                        width = imageProxy.width,
                                        height = imageProxy.height,
                                        rowStride = plane.rowStride,
                                        pixelStride = plane.pixelStride
                                    )
                                    onLightTelemetry(telemetry)
                                }
                            } catch (_: Throwable) {
                                // Metering failures must never disrupt the viewfinder
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }

                provider.unbindAll()
                val camera = try {
                    provider.bindToLifecycle(owner, selector, preview, capture, analysis)
                } catch (_: IllegalArgumentException) {
                    // Fallback on devices whose stream configuration rejects 3 simultaneous use cases
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, selector, preview, capture)
                }
                activeCamera = camera
                currentPreview = preview
                imageCapture = capture

                val c2Info = Camera2CameraInfo.from(camera.cameraInfo)
                activeCameraId = c2Info.cameraId
                val caps = c2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                val supportsRaw = caps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

                camera.cameraControl.enableTorch(flashOption == FlashModeOption.TORCH)
                applyAeAwbLockToActiveCamera()

                val zoomState = camera.cameraInfo.zoomState.value
                val minZ = zoomState?.minZoomRatio ?: 1.0f
                val maxZ = zoomState?.maxZoomRatio ?: 5.0f
                val supportsEv = camera.cameraInfo.exposureState.isExposureCompensationSupported
                onCapabilitiesChanged(minZ, maxZ, camera.cameraInfo.hasFlashUnit(), supportsEv, supportsRaw)
            } catch (t: Throwable) {
                onError("Camera bind failed: ${t.message ?: "unknown error"}")
            }
        }, mainExecutor)
    }

    fun setAeAwbLock(locked: Boolean) {
        aeAwbLocked = locked
        applyAeAwbLockToActiveCamera()
    }

    private fun applyAeAwbLockToActiveCamera() {
        val camera = activeCamera ?: return
        try {
            val opts = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, aeAwbLocked)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, aeAwbLocked)
                .build()
            Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(opts)
        } catch (_: Throwable) {
            // Non-fatal on devices that ignore AE/AWB lock keys
        }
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
                        // Keep front camera mirrored in live viewfinder only; save stills in true orientation
                        onCaptured(bytes, rotation, false)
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

    /**
     * Momentarily releases CameraX, captures synchronized RAW_SENSOR (.dng) + JPEG via Camera2,
     * then seamlessly rebinds the live viewfinder. Falls back to standard JPEG on error.
     */
    fun captureRawAndJpeg(
        onCaptured: (jpegBytes: ByteArray, dngBytes: ByteArray?, rotationDegrees: Int, mirrored: Boolean) -> Unit,
        onCaptureError: (Throwable) -> Unit
    ) {
        val camId = activeCameraId
        val provider = cameraProvider
        val owner = lifecycleOwner
        val st = surfaceTexture
        val rotation = activeCamera?.cameraInfo?.sensorRotationDegrees ?: 90
        if (camId == null || provider == null || owner == null || st == null) {
            captureStillJpeg({ bytes, rot, mir -> onCaptured(bytes, null, rot, mir) }, onCaptureError)
            return
        }

        mainExecutor.execute {
            provider.unbindAll()
            captureExecutor.execute {
                try {
                    val payload = Camera2RawCaptureHelper.captureSynchronized(
                        context = context,
                        cameraId = camId,
                        rotationDegrees = rotation
                    )
                    mainExecutor.execute { bindCamera(owner, st) }
                    // Keep front camera mirrored in live viewfinder only; save stills in true orientation
                    onCaptured(payload.jpegBytes, payload.dngBytes, payload.rotationDegrees, false)
                } catch (t: Throwable) {
                    mainExecutor.execute {
                        bindCamera(owner, st)
                        onError("RAW fallback to JPEG: ${t.message}")
                    }
                    onCaptureError(t)
                }
            }
        }
    }

    fun shutdown() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Throwable) {
        }
        captureExecutor.shutdown()
        analyzerExecutor.shutdown()
    }

    private fun mapFlashMode(option: FlashModeOption): Int = when (option) {
        FlashModeOption.OFF, FlashModeOption.TORCH -> ImageCapture.FLASH_MODE_OFF
        FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
    }
}
