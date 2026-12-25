package com.veryinterestingcam.app.model

/**
 * Eight curated factory film & editorial presets tuned for tactile straight-out-of-camera burn-in.
 */
object BuiltInPresets {

    fun all(): List<CameraPreset> = listOf(
        superNatural(),
        gold200(),
        portra400(),
        cine800T(),
        chrome(),
        trixNoir(),
        matte90s(),
        slide64()
    )

    fun byId(id: String): CameraPreset? = all().firstOrNull { it.id == id }

    private fun hsl(vararg entries: Pair<Int, HslBandAdjustment>): List<HslBandAdjustment> {
        val list = MutableList(HslBandAdjustment.BAND_COUNT) { HslBandAdjustment() }
        for ((idx, adj) in entries) {
            if (idx in 0 until HslBandAdjustment.BAND_COUNT) {
                list[idx] = adj
            }
        }
        return list
    }

    private fun superNatural() = CameraPreset(
        id = "builtin_super",
        name = "SUPER",
        subtitle = "Clean natural contrast · Zero gimmick",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFFF5420,
        paletteHex = listOf(0xFF1E2024, 0xFF5A6270, 0xFF9EA5AF, 0xFFEDEAE2, 0xFFFF5420),
        grade = ColorGradeParams(
            exposureEv = 0.05f,
            contrast = 0.14f,
            highlights = -0.18f,
            shadows = 0.12f,
            whites = 0.08f,
            blacks = -0.06f,
            fade = 0.01f,
            highlightRolloff = 0.30f,
            temperature = 0.04f,
            tint = 0.01f,
            vibrance = 0.12f,
            saturation = 0.02f,
            skinProtection = 0.35f,
            grainAmount = 0.06f,
            grainSize = 0.9f,
            vignette = 0.12f,
            clarity = 0.10f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_4_3,
            defaultEvBias = 0f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Balanced neutral latitude with subtle shadow lift."
    )

    private fun gold200() = CameraPreset(
        id = "builtin_gold_200",
        name = "GOLD 200",
        subtitle = "Sunny amber daylight · Nostalgic warmth",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFF59E0B,
        paletteHex = listOf(0xFF2B2118, 0xFF8B5E34, 0xFFD9A05B, 0xFFF4D58D, 0xFF4A7C7E),
        grade = ColorGradeParams(
            exposureEv = 0.10f,
            contrast = 0.18f,
            highlights = -0.15f,
            shadows = 0.14f,
            whites = 0.10f,
            blacks = -0.04f,
            fade = 0.04f,
            highlightRolloff = 0.45f,
            temperature = 0.34f,
            tint = 0.06f,
            vibrance = 0.20f,
            saturation = 0.08f,
            skinProtection = 0.50f,
            splitTone = SplitToneParams(
                shadowHueDeg = 198f,
                shadowStrength = 0.16f,
                highlightHueDeg = 42f,
                highlightStrength = 0.30f,
                balance = 0.12f
            ),
            hslBands = hsl(
                1 to HslBandAdjustment(hueShiftDeg = -3f, saturation = 0.12f, luminance = 0.06f),
                2 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.22f, luminance = 0.08f),
                3 to HslBandAdjustment(hueShiftDeg = -14f, saturation = -0.18f, luminance = -0.06f),
                5 to HslBandAdjustment(hueShiftDeg = -8f, saturation = -0.08f, luminance = -0.04f)
            ),
            grainAmount = 0.24f,
            grainSize = 1.05f,
            halation = 0.16f,
            bloom = 0.16f,
            vignette = 0.22f,
            clarity = -0.06f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = 0.2f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = true
        ),
        tasteSummary = "Golden afternoon warmth with soft film grain & lifted highlights."
    )

    private fun portra400() = CameraPreset(
        id = "builtin_portra_400",
        name = "PORTRA 400",
        subtitle = "Soft pastel skin · Open airy shadows",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFE8A598,
        paletteHex = listOf(0xFF3E3532, 0xFF9C7A6E, 0xFFE2B6A1, 0xFFC7D3CC, 0xFFF5ECE3),
        grade = ColorGradeParams(
            exposureEv = 0.18f,
            contrast = -0.08f,
            highlights = -0.28f,
            shadows = 0.26f,
            whites = 0.04f,
            blacks = 0.06f,
            fade = 0.06f,
            highlightRolloff = 0.55f,
            temperature = 0.18f,
            tint = 0.08f,
            vibrance = 0.08f,
            saturation = -0.10f,
            skinProtection = 0.65f,
            splitTone = SplitToneParams(
                shadowHueDeg = 165f,
                shadowStrength = 0.10f,
                highlightHueDeg = 36f,
                highlightStrength = 0.18f,
                balance = 0.20f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = 4f, saturation = -0.08f, luminance = 0.06f),
                1 to HslBandAdjustment(hueShiftDeg = 2f, saturation = -0.12f, luminance = 0.12f),
                3 to HslBandAdjustment(hueShiftDeg = 8f, saturation = -0.26f, luminance = 0.04f),
                5 to HslBandAdjustment(hueShiftDeg = -6f, saturation = -0.16f, luminance = 0.08f)
            ),
            grainAmount = 0.16f,
            grainSize = 0.85f,
            halation = 0.08f,
            bloom = 0.14f,
            vignette = 0.14f,
            clarity = -0.14f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_4_3,
            defaultEvBias = 0.3f,
            frameStyle = FrameStyle.THIN_WHITE,
            burnDateStamp = false
        ),
        tasteSummary = "Airy latitude, gentle pastel greens, and flattering peach skin tones."
    )

    private fun cine800T() = CameraPreset(
        id = "builtin_cine_800t",
        name = "800T HALO",
        subtitle = "Tungsten night cinema · Red halation glow",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF38BDF8,
        paletteHex = listOf(0xFF0B1C26, 0xFF164E63, 0xFF22D3EE, 0xFFEF4444, 0xFFFDE68A),
        grade = ColorGradeParams(
            exposureEv = 0.0f,
            contrast = 0.26f,
            highlights = -0.22f,
            shadows = 0.16f,
            whites = 0.12f,
            blacks = -0.10f,
            fade = 0.05f,
            highlightRolloff = 0.50f,
            temperature = -0.36f,
            tint = 0.04f,
            vibrance = 0.22f,
            saturation = 0.04f,
            skinProtection = 0.40f,
            splitTone = SplitToneParams(
                shadowHueDeg = 192f,
                shadowStrength = 0.38f,
                highlightHueDeg = 32f,
                highlightStrength = 0.22f,
                balance = -0.15f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.24f, luminance = 0.04f),
                1 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.18f, luminance = 0.02f),
                4 to HslBandAdjustment(hueShiftDeg = -8f, saturation = 0.22f, luminance = 0.06f),
                5 to HslBandAdjustment(hueShiftDeg = -14f, saturation = 0.16f, luminance = -0.06f)
            ),
            grainAmount = 0.34f,
            grainSize = 1.25f,
            halation = 0.68f,
            bloom = 0.28f,
            vignette = 0.32f,
            clarity = 0.04f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_16_9,
            defaultEvBias = -0.3f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Cool cyan shadows with signature orange-red highlight halation."
    )

    private fun chrome() = CameraPreset(
        id = "builtin_chrome",
        name = "CHROME",
        subtitle = "Editorial documentary · Muted steel & rust",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF64748B,
        paletteHex = listOf(0xFF181C20, 0xFF475569, 0xFF94A3B8, 0xFFB45309, 0xFFE2E8F0),
        grade = ColorGradeParams(
            exposureEv = -0.08f,
            contrast = 0.34f,
            highlights = -0.26f,
            shadows = -0.12f,
            whites = 0.16f,
            blacks = -0.18f,
            fade = 0.03f,
            highlightRolloff = 0.32f,
            temperature = -0.06f,
            tint = -0.04f,
            vibrance = -0.08f,
            saturation = -0.26f,
            skinProtection = 0.30f,
            splitTone = SplitToneParams(
                shadowHueDeg = 212f,
                shadowStrength = 0.20f,
                highlightHueDeg = 46f,
                highlightStrength = 0.10f,
                balance = -0.05f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = 4f, saturation = 0.14f, luminance = -0.06f),
                3 to HslBandAdjustment(hueShiftDeg = -18f, saturation = -0.38f, luminance = -0.10f),
                5 to HslBandAdjustment(hueShiftDeg = -10f, saturation = -0.24f, luminance = -0.14f)
            ),
            grainAmount = 0.20f,
            grainSize = 0.95f,
            halation = 0.05f,
            vignette = 0.26f,
            clarity = 0.32f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = -0.2f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Punchy street-documentary contrast with desaturated cool blues."
    )

    private fun trixNoir() = CameraPreset(
        id = "builtin_trix_noir",
        name = "TRI-X NOIR",
        subtitle = "Silver gelatin B&W · Deep ink blacks",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFD4D4D8,
        paletteHex = listOf(0xFF0A0A0B, 0xFF27272A, 0xFF71717A, 0xFFD4D4D8, 0xFFFAFAFA),
        grade = ColorGradeParams(
            exposureEv = 0.0f,
            contrast = 0.46f,
            highlights = 0.10f,
            shadows = -0.20f,
            whites = 0.24f,
            blacks = -0.24f,
            fade = 0.04f,
            highlightRolloff = 0.40f,
            monochrome = true,
            saturation = -1f,
            skinProtection = 0.0f,
            grainAmount = 0.42f,
            grainSize = 1.35f,
            halation = 0.12f,
            vignette = 0.38f,
            clarity = 0.36f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = -0.2f,
            frameStyle = FrameStyle.FILM_BORDER,
            burnDateStamp = false
        ),
        tasteSummary = "Classic high-structure monochrome with crunchy silver grain."
    )

    private fun matte90s() = CameraPreset(
        id = "builtin_matte_90s",
        name = "MATTE 90S",
        subtitle = "Faded disposable · Creamy olive shadows",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF84A98C,
        paletteHex = listOf(0xFF2F3E46, 0xFF52796F, 0xFF84A98C, 0xFFCAD2C5, 0xFFE9C46A),
        grade = ColorGradeParams(
            exposureEv = 0.12f,
            contrast = -0.14f,
            highlights = -0.20f,
            shadows = 0.30f,
            whites = -0.12f,
            blacks = 0.18f,
            fade = 0.16f,
            highlightRolloff = 0.48f,
            temperature = 0.14f,
            tint = -0.12f,
            vibrance = -0.10f,
            saturation = -0.18f,
            skinProtection = 0.45f,
            splitTone = SplitToneParams(
                shadowHueDeg = 148f,
                shadowStrength = 0.24f,
                highlightHueDeg = 54f,
                highlightStrength = 0.16f,
                balance = 0.05f
            ),
            hslBands = hsl(
                2 to HslBandAdjustment(hueShiftDeg = -8f, saturation = 0.08f, luminance = 0.06f),
                3 to HslBandAdjustment(hueShiftDeg = 12f, saturation = -0.22f, luminance = -0.04f),
                4 to HslBandAdjustment(hueShiftDeg = -10f, saturation = -0.18f, luminance = 0.02f)
            ),
            grainAmount = 0.30f,
            grainSize = 1.2f,
            halation = 0.18f,
            bloom = 0.22f,
            vignette = 0.28f,
            clarity = -0.18f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_1_1,
            defaultEvBias = 0.1f,
            frameStyle = FrameStyle.INSTANT_MATTE,
            burnDateStamp = true
        ),
        tasteSummary = "Lifted milky matte blacks with green-tinted disposable warmth."
    )

    private fun slide64() = CameraPreset(
        id = "builtin_slide_64",
        name = "SLIDE 64",
        subtitle = "Crisp positive film · Rich ruby & cobalt",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFDC2626,
        paletteHex = listOf(0xFF1E1B4B, 0xFF1D4ED8, 0xFF15803D, 0xFFDC2626, 0xFFFACC15),
        grade = ColorGradeParams(
            exposureEv = -0.12f,
            contrast = 0.42f,
            highlights = 0.06f,
            shadows = -0.24f,
            whites = 0.18f,
            blacks = -0.22f,
            fade = 0.0f,
            highlightRolloff = 0.18f,
            temperature = 0.06f,
            tint = 0.04f,
            vibrance = 0.28f,
            saturation = 0.22f,
            skinProtection = 0.25f,
            splitTone = SplitToneParams(
                shadowHueDeg = 230f,
                shadowStrength = 0.14f,
                highlightHueDeg = 38f,
                highlightStrength = 0.08f,
                balance = -0.10f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = -2f, saturation = 0.26f, luminance = -0.06f),
                2 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.18f, luminance = 0.02f),
                3 to HslBandAdjustment(hueShiftDeg = 4f, saturation = 0.16f, luminance = -0.10f),
                5 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.28f, luminance = -0.12f)
            ),
            grainAmount = 0.10f,
            grainSize = 0.75f,
            halation = 0.04f,
            vignette = 0.30f,
            clarity = 0.26f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_XPAN,
            defaultEvBias = -0.3f,
            frameStyle = FrameStyle.FILM_BORDER,
            burnDateStamp = false
        ),
        tasteSummary = "Tight dynamic range with jewel-toned reds, deep blues, and crisp blacks."
    )
}
