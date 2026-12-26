package com.veryinterestingcam.app.model

/**
 * Aspect ratios supported for both live viewfinder framing and direct burn-in crop.
 */
enum class AspectRatioMode(
    val label: String,
    val ratioW: Int,
    val ratioH: Int
) {
    RATIO_4_3("4:3", 4, 3),
    RATIO_3_2("3:2", 3, 2),
    RATIO_16_9("16:9", 16, 9),
    RATIO_1_1("1:1", 1, 1),
    RATIO_XPAN("65:24", 65, 24);

    /** Width / Height when held in portrait orientation (e.g. 4:3 -> 0.75, 1:1 -> 1.0, XPan -> 24/65 or cinematic wide). */
    fun portraitAspectRatio(): Float {
        return when (this) {
            // XPan stays ultra-wide panoramic even inside the vertical camera viewfinder.
            RATIO_XPAN -> ratioW.toFloat() / ratioH.toFloat()
            RATIO_1_1 -> 1.0f
            else -> ratioH.toFloat() / ratioW.toFloat()
        }
    }

    /** Landscape width / height ratio (used when cropping raw sensor dimensions consistently). */
    fun landscapeAspectRatio(): Float = ratioW.toFloat() / ratioH.toFloat()

    /** Effective target width/height ratio given the source image orientation. */
    fun targetAspectFor(srcWidth: Int, srcHeight: Int): Float {
        if (this == RATIO_1_1) return 1.0f
        if (this == RATIO_XPAN) return ratioW.toFloat() / ratioH.toFloat()
        val isPortrait = srcHeight > srcWidth
        return if (isPortrait) {
            ratioH.toFloat() / ratioW.toFloat()
        } else {
            ratioW.toFloat() / ratioH.toFloat()
        }
    }
}

enum class FrameStyle(val label: String) {
    NONE("NONE"),
    THIN_WHITE("GALLERY"),
    INSTANT_MATTE("INSTANT"),
    FILM_BORDER("FILM")
}

enum class GridMode(val label: String) {
    OFF("OFF"),
    THIRDS("3×3"),
    GOLDEN("PHI"),
    CROSSHAIR("+")
}

enum class FlashModeOption(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("LED")
}

enum class PreProcessingMode(val label: String) {
    NATURAL_CLEAN("CLEAN"),
    STANDARD("STD"),
    FLAT_PROTECT("FLAT")
}

enum class PresetSource(val label: String) {
    BUILT_IN("FACTORY"),
    CUSTOM("CUSTOM"),
    TASTE_PROFILE("TASTE"),
    BEFORE_AFTER_LUT("LUT MATCH"),
    IMPORTED_CUBE("CUBE")
}

/**
 * 8-band HSL selective color adjustment.
 * Band order: Red (0), Orange (1), Yellow (2), Green (3), Aqua (4), Blue (5), Purple (6), Magenta (7).
 */
data class HslBandAdjustment(
    val hueShiftDeg: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f
) {
    fun clamped(): HslBandAdjustment = HslBandAdjustment(
        hueShiftDeg = hueShiftDeg.coerceIn(-30f, 30f),
        saturation = saturation.coerceIn(-1f, 1f),
        luminance = luminance.coerceIn(-1f, 1f)
    )

    companion object {
        const val BAND_COUNT = 8
        val BAND_NAMES = listOf("RED", "ORG", "YEL", "GRN", "AQU", "BLU", "PUR", "MAG")
        val BAND_CENTERS_DEG = floatArrayOf(0f, 32f, 60f, 120f, 180f, 225f, 275f, 320f)
        val BAND_SWATCH_HEX = longArrayOf(
            0xFFE5484D,
            0xFFF76B15,
            0xFFF5D90A,
            0xFF46A758,
            0xFF12A594,
            0xFF3E63DD,
            0xFF8E4EC6,
            0xFFE93D82
        )

        fun neutralList(): List<HslBandAdjustment> = List(BAND_COUNT) { HslBandAdjustment() }
    }
}

data class SplitToneParams(
    val shadowHueDeg: Float = 210f,
    val shadowStrength: Float = 0f,
    val highlightHueDeg: Float = 42f,
    val highlightStrength: Float = 0f,
    val balance: Float = 0f
) {
    fun clamped(): SplitToneParams = SplitToneParams(
        shadowHueDeg = ((shadowHueDeg % 360f) + 360f) % 360f,
        shadowStrength = shadowStrength.coerceIn(0f, 1f),
        highlightHueDeg = ((highlightHueDeg % 360f) + 360f) % 360f,
        highlightStrength = highlightStrength.coerceIn(0f, 1f),
        balance = balance.coerceIn(-1f, 1f)
    )
}

/**
 * Complete parametric grading recipe applied identically in OpenGL ES 3.0 shaders and CPU fallback.
 */
data class ColorGradeParams(
    // Tone
    val exposureEv: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val fade: Float = 0f,
    val highlightRolloff: Float = 0.30f,
    // Color
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val skinProtection: Float = 0.35f,
    val monochrome: Boolean = false,
    // Split tone
    val splitTone: SplitToneParams = SplitToneParams(),
    // 8-band selective HSL
    val hslBands: List<HslBandAdjustment> = HslBandAdjustment.neutralList(),
    // Optics & Film
    val grainAmount: Float = 0f,
    val grainSize: Float = 1.0f,
    val halation: Float = 0f,
    val bloom: Float = 0f,
    val vignette: Float = 0f,
    val clarity: Float = 0f,
    // 3D LUT blend strength (when a custom .cube / calibrated LUT is attached)
    val lutStrength: Float = 1.0f
) {
    fun normalized(): ColorGradeParams {
        val bands = MutableList(HslBandAdjustment.BAND_COUNT) { idx ->
            hslBands.getOrNull(idx)?.clamped() ?: HslBandAdjustment()
        }
        return copy(
            exposureEv = exposureEv.coerceIn(-2f, 2f),
            contrast = contrast.coerceIn(-1f, 1f),
            highlights = highlights.coerceIn(-1f, 1f),
            shadows = shadows.coerceIn(-1f, 1f),
            whites = whites.coerceIn(-1f, 1f),
            blacks = blacks.coerceIn(-1f, 1f),
            fade = fade.coerceIn(0f, 0.35f),
            highlightRolloff = highlightRolloff.coerceIn(0f, 1f),
            temperature = temperature.coerceIn(-1f, 1f),
            tint = tint.coerceIn(-1f, 1f),
            vibrance = vibrance.coerceIn(-1f, 1f),
            saturation = saturation.coerceIn(-1f, 1f),
            skinProtection = skinProtection.coerceIn(0f, 1f),
            splitTone = splitTone.clamped(),
            hslBands = bands,
            grainAmount = grainAmount.coerceIn(0f, 1f),
            grainSize = grainSize.coerceIn(0.5f, 2.0f),
            halation = halation.coerceIn(0f, 1f),
            bloom = bloom.coerceIn(0f, 1f),
            vignette = vignette.coerceIn(0f, 1f),
            clarity = clarity.coerceIn(-1f, 1f),
            lutStrength = lutStrength.coerceIn(0f, 1f)
        )
    }
}

data class BurnInCameraSettings(
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val defaultEvBias: Float = 0f,
    val frameStyle: FrameStyle = FrameStyle.NONE,
    val burnDateStamp: Boolean = false
) {
    fun normalized(): BurnInCameraSettings = copy(
        defaultEvBias = defaultEvBias.coerceIn(-2f, 2f)
    )
}

data class CameraPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val source: PresetSource,
    val accentColorHex: Long,
    val paletteHex: List<Long>,
    val grade: ColorGradeParams,
    val cameraSettings: BurnInCameraSettings = BurnInCameraSettings(),
    val customLutFileName: String? = null,
    val isFavorite: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val tasteSummary: String? = null
) {
    fun normalized(): CameraPreset = copy(
        grade = grade.normalized(),
        cameraSettings = cameraSettings.normalized(),
        paletteHex = if (paletteHex.isEmpty()) listOf(accentColorHex) else paletteHex.take(5)
    )
}

data class TasteAnalysisResult(
    val preset: CameraPreset,
    val lut3DData: FloatArray? = null,
    val lutSize: Int = 0,
    val consistencyScore: Float,
    val photoCount: Int,
    val styleTags: List<String>,
    val toneCurvePreview: List<Float>,
    val paletteHex: List<Long>
)

data class BeforeAfterCalibrationResult(
    val preset: CameraPreset,
    val lut3DData: FloatArray,
    val lutSize: Int,
    val psnrDb: Float,
    val meanDeltaE: Float,
    val coveragePercent: Float,
    val alignmentCorrelation: Float,
    val warningMessage: String?
)

data class CapturedPhotoItem(
    val contentUri: String,
    val displayName: String,
    val dateTakenMs: Long,
    val width: Int,
    val height: Int,
    val presetName: String?
)
