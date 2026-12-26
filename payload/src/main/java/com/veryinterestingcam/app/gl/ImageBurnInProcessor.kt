package com.veryinterestingcam.app.gl

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import com.veryinterestingcam.app.color.CpuBurnInProcessor
import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.imaging.BitmapImageAdapter
import com.veryinterestingcam.app.model.CameraPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-resolution offscreen still burn-in processor.
 * Runs the exact same GLSL ES 3.00 pipeline via headless EGL14 Pbuffer + FBO,
 * with automatic CPU fallback if any device GPU driver rejects offscreen ES 3.0.
 * Afterwards burns optional gallery/instant/film border and vintage quartz date stamp directly into pixels.
 */
object ImageBurnInProcessor {

    private const val MAX_OUTPUT_EDGE = 4096

    fun burnIn(
        sourceBitmap: Bitmap,
        preset: CameraPreset,
        lut3D: Lut3D?,
        digitalEvFallback: Float = 0f,
        highlightProtect: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
        gradeFunctionsGlslOverride: String? = null
    ): Bitmap {
        val effectiveGrade = preset.grade.copy(
            exposureEv = (preset.grade.exposureEv + digitalEvFallback).coerceIn(-2f, 2f)
        ).normalized()

        val graded = try {
            burnInOpenGlEs3(
                source = sourceBitmap,
                grade = effectiveGrade,
                lut3D = lut3D,
                targetAspect = preset.cameraSettings.aspectRatio.targetAspectFor(sourceBitmap.width, sourceBitmap.height),
                grainSeed = (timestampMs % 997L).toFloat() * 0.71f,
                highlightProtect = highlightProtect,
                gradeFunctionsGlslOverride = gradeFunctionsGlslOverride
            )
        } catch (_: Throwable) {
            // Safe fallback so shutter capture never fails on eccentric emulator/vendor drivers
            val rgb = BitmapImageAdapter.bitmapToRgbImage(sourceBitmap, maxDim = 2048)
            val cpuOut = CpuBurnInProcessor.process(
                source = rgb,
                grade = effectiveGrade,
                lut3D = lut3D,
                aspectRatio = preset.cameraSettings.aspectRatio,
                grainSeed = (timestampMs % 997L).toFloat() * 0.71f,
                highlightProtect = highlightProtect
            )
            BitmapImageAdapter.rgbImageToBitmap(cpuOut)
        }

        return BitmapImageAdapter.applyFrameAndDateStamp(
            source = graded,
            frameStyle = preset.cameraSettings.frameStyle,
            burnDateStamp = preset.cameraSettings.burnDateStamp,
            presetName = preset.name,
            timestampMs = timestampMs
        )
    }

    private fun burnInOpenGlEs3(
        source: Bitmap,
        grade: com.veryinterestingcam.app.model.ColorGradeParams,
        lut3D: Lut3D?,
        targetAspect: Float,
        grainSeed: Float,
        highlightProtect: Boolean,
        gradeFunctionsGlslOverride: String? = null
    ): Bitmap {
        val srcW = source.width
        val srcH = source.height
        val srcAspect = srcW.toFloat() / srcH.toFloat()

        // Compute normalized center-crop UV rectangle
        val uvScaleX: Float
        val uvScaleY: Float
        if (srcAspect > targetAspect) {
            uvScaleX = (targetAspect / srcAspect).coerceIn(0.05f, 1f)
            uvScaleY = 1f
        } else {
            uvScaleX = 1f
            uvScaleY = (srcAspect / targetAspect).coerceIn(0.05f, 1f)
        }
        val uvOffsetX = (1f - uvScaleX) * 0.5f
        val uvOffsetY = (1f - uvScaleY) * 0.5f

        var outW = (srcW * uvScaleX).roundToInt().coerceAtLeast(1)
        var outH = (srcH * uvScaleY).roundToInt().coerceAtLeast(1)
        val maxEdge = maxOf(outW, outH)
        if (maxEdge > MAX_OUTPUT_EDGE) {
            val scale = MAX_OUTPUT_EDGE.toFloat() / maxEdge.toFloat()
            outW = (outW * scale).roundToInt().coerceAtLeast(1)
            outH = (outH * scale).roundToInt().coerceAtLeast(1)
        }

        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var program = 0
        var inputTex = 0
        var lutTex = 0
        var outputTex = 0
        var fbo = 0

        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) throw RuntimeException("No EGL display")
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(display, versions, 0, versions, 1)) {
                throw RuntimeException("eglInitialize failed")
            }

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                throw RuntimeException("No EGL ES 3.0 config")
            }
            val config = configs[0] ?: throw RuntimeException("Null EGL config")

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) throw RuntimeException("eglCreateContext failed")

            val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, pbufferAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) throw RuntimeException("eglCreatePbufferSurface failed")

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                throw RuntimeException("eglMakeCurrent failed")
            }

            // Respect device max texture size
            val maxTexArr = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
            val safeLimit = min(MAX_OUTPUT_EDGE, maxTexArr[0].coerceAtLeast(1024))
            val curMax = maxOf(outW, outH)
            if (curMax > safeLimit) {
                val scale = safeLimit.toFloat() / curMax.toFloat()
                outW = (outW * scale).roundToInt().coerceAtLeast(1)
                outH = (outH * scale).roundToInt().coerceAtLeast(1)
            }

            // Build offscreen FBO
            val texIds = IntArray(3)
            GLES30.glGenTextures(3, texIds, 0)
            inputTex = texIds[0]
            lutTex = texIds[1]
            outputTex = texIds[2]

            // Upload source bitmap as RGBA texture
            val safeSrc = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, inputTex)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, safeSrc, 0)
            if (safeSrc !== source) safeSrc.recycle()

            // Upload 3D LUT (or 2x2x2 identity so sampler3D is always valid)
            val effectiveLut = lut3D ?: Lut3D.identity(2)
            val lutBytes = effectiveLut.toRgb8ByteArray()
            val lutBuf = ByteBuffer.allocateDirect(lutBytes.size).order(ByteOrder.nativeOrder()).apply {
                put(lutBytes)
                position(0)
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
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
                effectiveLut.size,
                effectiveLut.size,
                effectiveLut.size,
                0,
                GLES30.GL_RGB,
                GLES30.GL_UNSIGNED_BYTE,
                lutBuf
            )

            // Output RGBA8 texture attached to FBO
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outputTex)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA8,
                outW,
                outH,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                null
            )

            val fboIds = IntArray(1)
            GLES30.glGenFramebuffers(1, fboIds, 0)
            fbo = fboIds[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER,
                GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D,
                outputTex,
                0
            )
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                throw RuntimeException("Offscreen FBO incomplete")
            }

            val desiredFrag = ShaderSources.buildStillFragmentShader(gradeFunctionsGlslOverride)
            program = try {
                ShaderSources.linkProgram(
                    ShaderSources.STILL_VERTEX_SHADER,
                    desiredFrag
                )
            } catch (_: Throwable) {
                ShaderSources.linkProgram(
                    ShaderSources.STILL_VERTEX_SHADER,
                    ShaderSources.STILL_FRAGMENT_SHADER
                )
            }
            val binder = GradeUniformBinder(program)

            GLES30.glViewport(0, 0, outW, outH)
            GLES30.glUseProgram(program)

            val uInputTex = GLES30.glGetUniformLocation(program, "uInputTex")
            val uCropRect = GLES30.glGetUniformLocation(program, "uCropRect")
            val uFlipY = GLES30.glGetUniformLocation(program, "uFlipY")

            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, inputTex)
            GLES30.glUniform1i(uInputTex, 0)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)

            GLES30.glUniform4f(uCropRect, uvOffsetX, uvOffsetY, uvScaleX, uvScaleY)
            // GLUtils.texImage2D uploads Bitmap row 0 (top) to OpenGL v=0, and glReadPixels reads
            // FBO row 0 (v=0) directly into Bitmap row 0 (top), so uFlipY must be 0.0f to stay upright.
            GLES30.glUniform1f(uFlipY, 0.0f)

            binder.bind(
                gradeIn = grade,
                lutEnabled = lut3D != null,
                lutSize = effectiveLut.size,
                texWidth = srcW,
                texHeight = srcH,
                outWidth = outW,
                outHeight = outH,
                grainSeed = grainSeed,
                splitEnabled = false,
                splitPosition = 0.5f,
                highlightProtect = highlightProtect
            )

            val quadBuf = ByteBuffer.allocateDirect(STILL_QUAD.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(STILL_QUAD)
                    position(0)
                }

            quadBuf.position(0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuf)

            quadBuf.position(2)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuf)

            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glFinish()

            val pixelBuf = ByteBuffer.allocateDirect(outW * outH * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, outW, outH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuf)
            pixelBuf.position(0)

            val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            outBitmap.copyPixelsFromBuffer(pixelBuf)
            return outBitmap
        } finally {
            if (fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            if (inputTex != 0 || lutTex != 0 || outputTex != 0) {
                GLES30.glDeleteTextures(3, intArrayOf(inputTex, lutTex, outputTex), 0)
            }
            if (program != 0) GLES30.glDeleteProgram(program)
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
            }
        }
    }

    private val STILL_QUAD = floatArrayOf(
        -1f, -1f, 0f, 0f,
        1f, -1f, 1f, 0f,
        -1f, 1f, 0f, 1f,
        1f, 1f, 1f, 1f
    )
}
