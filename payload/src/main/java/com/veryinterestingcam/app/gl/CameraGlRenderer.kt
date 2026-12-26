package com.veryinterestingcam.app.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.model.ColorGradeParams
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Real-time OpenGL ES 3.0 viewfinder renderer.
 * Displays the CameraX Preview stream through the exact same GLSL ES 3.00 grade + 3D LUT pipeline
 * used during full-resolution still burn-in capture.
 */
class CameraGlRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onFrameAvailableCallback: () -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var activeGrade: ColorGradeParams = ColorGradeParams()
    /** Applied ONLY when the camera sensor lacks hardware exposure compensation (prevents double EV). */
    @Volatile var digitalEvFallback: Float = 0f
    @Volatile var highlightProtect: Boolean = false
    @Volatile var zebraEnabled: Boolean = false
    @Volatile var splitCompareEnabled: Boolean = false
    @Volatile var splitComparePosition: Float = 0.5f
    @Volatile var isFrontCamera: Boolean = false
    @Volatile var targetAspectRatio: Float = 3f / 4f
    @Volatile var bufferWidth: Int = 1080
    @Volatile var bufferHeight: Int = 1440

    @Volatile private var pendingLut: Lut3D? = null
    @Volatile private var clearPendingLut: Boolean = false
    private var lastAssignedLut: Lut3D? = null

    @Volatile private var pendingGradeFunctionsOverride: String? = null
    @Volatile private var shaderOverrideDirty: Boolean = false
    private var appliedGradeFunctionsOverride: String? = null

    private val frameAvailable = AtomicBoolean(false)

    private var program = 0
    private var uniformBinder: GradeUniformBinder? = null
    private var uStMatrixLoc = -1
    private var uCropMatrixLoc = -1
    private var uCameraTexLoc = -1
    private var uZebraEnabledLoc = -1
    private var uZebraPhaseLoc = -1

    private var oesTextureId = 0
    private var lutTextureId = 0
    private var lutLoaded = false
    private var currentLutSize = 2

    private var surfaceTexture: SurfaceTexture? = null
    private val stMatrix = FloatArray(16)
    private val cropMatrix = FloatArray(16)

    private var viewWidth = 1080
    private var viewHeight = 1440
    private var frameCounter = 0L

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(QUAD_DATA.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_DATA)
            position(0)
        }

    fun updateLut(lut: Lut3D?) {
        if (lut === lastAssignedLut) return
        lastAssignedLut = lut
        if (lut == null) {
            pendingLut = null
            clearPendingLut = true
        } else {
            clearPendingLut = false
            pendingLut = lut
        }
    }

    fun updateGradeFunctionsOverride(glsl: String?) {
        val normalized = glsl?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == pendingGradeFunctionsOverride && normalized == appliedGradeFunctionsOverride) return
        pendingGradeFunctionsOverride = normalized
        shaderOverrideDirty = true
    }

    private fun compileAndInstallProgram(gradeOverride: String?) {
        val desiredFrag = ShaderSources.buildCameraFragmentShader(gradeOverride)
        val newProgram = try {
            ShaderSources.linkProgram(ShaderSources.CAMERA_VERTEX_SHADER, desiredFrag)
        } catch (_: Throwable) {
            if (program != 0 && gradeOverride != null) {
                // Keep existing working program intact if a remote override fails compilation
                return
            }
            ShaderSources.linkProgram(ShaderSources.CAMERA_VERTEX_SHADER, ShaderSources.CAMERA_FRAGMENT_SHADER)
        }
        val oldProgram = program
        program = newProgram
        uniformBinder = GradeUniformBinder(newProgram)
        uStMatrixLoc = GLES30.glGetUniformLocation(newProgram, "uStMatrix")
        uCropMatrixLoc = GLES30.glGetUniformLocation(newProgram, "uCropMatrix")
        uCameraTexLoc = GLES30.glGetUniformLocation(newProgram, "uCameraTex")
        uZebraEnabledLoc = GLES30.glGetUniformLocation(newProgram, "uZebraEnabled")
        uZebraPhaseLoc = GLES30.glGetUniformLocation(newProgram, "uZebraPhase")
        appliedGradeFunctionsOverride = if (desiredFrag !== ShaderSources.CAMERA_FRAGMENT_SHADER) gradeOverride else null
        if (oldProgram != 0) {
            GLES30.glDeleteProgram(oldProgram)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.043f, 0.047f, 0.055f, 1.0f)

        program = 0
        shaderOverrideDirty = false
        compileAndInstallProgram(pendingGradeFunctionsOverride)

        oesTextureId = createOesTexture()
        lutTextureId = createIdentityLut3DTexture()
        lutLoaded = false
        currentLutSize = 2
        if (lastAssignedLut != null) {
            pendingLut = lastAssignedLut
        }

        surfaceTexture?.release()
        val st = SurfaceTexture(oesTextureId).apply {
            setDefaultBufferSize(bufferWidth, bufferHeight)
            setOnFrameAvailableListener {
                frameAvailable.set(true)
                onFrameAvailableCallback()
            }
        }
        surfaceTexture = st
        onSurfaceTextureReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        if (frameAvailable.compareAndSet(true, false)) {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
        }

        // Handle pending 3D LUT texture swaps on the GL thread
        if (clearPendingLut) {
            clearPendingLut = false
            uploadLut3DTexture(Lut3D.identity(2))
            lutLoaded = false
            currentLutSize = 2
        } else {
            val lut = pendingLut
            if (lut != null) {
                pendingLut = null
                uploadLut3DTexture(lut)
                lutLoaded = true
                currentLutSize = lut.size
            }
        }

        // Handle pending live GLSL shader override swap on the GL thread
        if (shaderOverrideDirty) {
            shaderOverrideDirty = false
            compileAndInstallProgram(pendingGradeFunctionsOverride)
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(program)

        updateCropMatrix()

        GLES30.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        GLES30.glUniformMatrix4fv(uCropMatrixLoc, 1, false, cropMatrix, 0)
        GLES30.glUniform1i(uZebraEnabledLoc, if (zebraEnabled) 1 else 0)
        GLES30.glUniform1f(uZebraPhaseLoc, (frameCounter % 28L).toFloat() * 0.5f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glUniform1i(uCameraTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)

        val effectiveGrade = activeGrade.copy(
            exposureEv = (activeGrade.exposureEv + digitalEvFallback).coerceIn(-2f, 2f)
        )
        // Slowly drift film grain seed for organic cinema viewfinder shimmer
        val grainSeed = ((frameCounter++ / 2L) % 97L).toFloat() * 1.13f

        uniformBinder?.bind(
            gradeIn = effectiveGrade,
            lutEnabled = lutLoaded,
            lutSize = currentLutSize,
            texWidth = bufferWidth,
            texHeight = bufferHeight,
            outWidth = viewWidth,
            outHeight = viewHeight,
            grainSeed = grainSeed,
            splitEnabled = splitCompareEnabled,
            splitPosition = splitComparePosition,
            highlightProtect = highlightProtect
        )

        quadVertices.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadVertices)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun updateCropMatrix() {
        Matrix.setIdentityM(cropMatrix, 0)
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val isRotated90 = kotlin.math.abs(stMatrix[0]) < 0.5f && kotlin.math.abs(stMatrix[5]) < 0.5f
        val dispW = if (isRotated90) bufferHeight else bufferWidth
        val dispH = if (isRotated90) bufferWidth else bufferHeight
        val bufAspect = if (dispH > 0) dispW.toFloat() / dispH.toFloat() else 3f / 4f
        // Fill viewport cleanly without stretching across portrait/landscape sensor orientations
        var scaleX = 1f
        var scaleY = 1f
        if (bufAspect > viewAspect) {
            scaleX = viewAspect / bufAspect
        } else {
            scaleY = bufAspect / viewAspect
        }
        val offsetX = (1f - scaleX) * 0.5f
        val offsetY = (1f - scaleY) * 0.5f

        if (isFrontCamera) {
            // Mirror horizontally around center
            Matrix.translateM(cropMatrix, 0, 1f - offsetX, offsetY, 0f)
            Matrix.scaleM(cropMatrix, 0, -scaleX, scaleY, 1f)
        } else {
            Matrix.translateM(cropMatrix, 0, offsetX, offsetY, 0f)
            Matrix.scaleM(cropMatrix, 0, scaleX, scaleY, 1f)
        }
    }

    fun release() {
        surfaceTexture?.release()
        surfaceTexture = null
        if (oesTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
        if (lutTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(lutTextureId), 0)
            lutTextureId = 0
        }
        if (program != 0) {
            GLES30.glDeleteProgram(program)
            program = 0
        }
    }

    private fun createOesTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun createIdentityLut3DTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        lutTextureId = ids[0]
        uploadLut3DTexture(Lut3D.identity(2))
        return ids[0]
    }

    private fun uploadLut3DTexture(lut: Lut3D) {
        val bytes = lut.toRgb8ByteArray()
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes).position(0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGB8,
            lut.size,
            lut.size,
            lut.size,
            0,
            GLES30.GL_RGB,
            GLES30.GL_UNSIGNED_BYTE,
            buf
        )
    }

    companion object {
        // Interleaved NDC (x, y) and UV (u, v) for full-screen triangle strip
        private val QUAD_DATA = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f
        )
    }
}
