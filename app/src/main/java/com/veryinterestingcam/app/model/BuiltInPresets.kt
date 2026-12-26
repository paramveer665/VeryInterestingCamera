package com.veryinterestingcam.app.model

/**
 * Sixteen curated factory film, editorial, and master-inspired presets tuned for tactile straight-out-of-camera burn-in.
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
        slide64(),
        rainPane(),
        solarSlide(),
        zoneSilver(),
        sodiumDusk(),
        suburbMist(),
        ochreAtlas(),
        harborPastel(),
        alleyBeam()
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

    private fun rainPane() = CameraPreset(
        id = "builtin_rain_pane",
        name = "RAIN PANE",
        subtitle = "Misty street glass · Crimson & muted slate",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFC81E3B,
        paletteHex = listOf(0xFF1A2220, 0xFF4F5D52, 0xFF8C9286, 0xFFC81E3B, 0xFFE5CFA3),
        grade = ColorGradeParams(
            exposureEv = -0.08f,
            contrast = 0.22f,
            highlights = -0.24f,
            shadows = -0.14f,
            whites = 0.04f,
            blacks = -0.16f,
            fade = 0.07f,
            highlightRolloff = 0.50f,
            temperature = 0.08f,
            tint = -0.06f,
            vibrance = 0.10f,
            saturation = -0.18f,
            skinProtection = 0.40f,
            splitTone = SplitToneParams(
                shadowHueDeg = 172f,
                shadowStrength = 0.22f,
                highlightHueDeg = 38f,
                highlightStrength = 0.16f,
                balance = -0.08f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = -2f, saturation = 0.42f, luminance = -0.06f),
                2 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.16f, luminance = 0.02f),
                3 to HslBandAdjustment(hueShiftDeg = 14f, saturation = -0.34f, luminance = -0.08f),
                4 to HslBandAdjustment(hueShiftDeg = 6f, saturation = -0.20f, luminance = -0.04f),
                5 to HslBandAdjustment(hueShiftDeg = -8f, saturation = -0.28f, luminance = -0.10f)
            ),
            grainAmount = 0.26f,
            grainSize = 1.10f,
            halation = 0.18f,
            bloom = 0.26f,
            vignette = 0.30f,
            clarity = -0.16f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = -0.2f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Painterly overcast restraint anchored by deep crimson and muted olive shadows."
    )

    private fun solarSlide() = CameraPreset(
        id = "builtin_solar_slide",
        name = "SOLAR SLIDE",
        subtitle = "Hard-sun street · Dense shadow & vivid color",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFEA580C,
        paletteHex = listOf(0xFF0F172A, 0xFF1D4ED8, 0xFF0D9488, 0xFFEA580C, 0xFFFACC15),
        grade = ColorGradeParams(
            exposureEv = -0.16f,
            contrast = 0.38f,
            highlights = -0.10f,
            shadows = -0.26f,
            whites = 0.14f,
            blacks = -0.22f,
            fade = 0.01f,
            highlightRolloff = 0.24f,
            temperature = 0.14f,
            tint = 0.02f,
            vibrance = 0.30f,
            saturation = 0.20f,
            skinProtection = 0.30f,
            splitTone = SplitToneParams(
                shadowHueDeg = 222f,
                shadowStrength = 0.20f,
                highlightHueDeg = 34f,
                highlightStrength = 0.18f,
                balance = -0.12f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = -2f, saturation = 0.28f, luminance = -0.08f),
                1 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.22f, luminance = 0.02f),
                2 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.20f, luminance = 0.04f),
                4 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.24f, luminance = -0.04f),
                5 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.30f, luminance = -0.14f)
            ),
            grainAmount = 0.18f,
            grainSize = 0.90f,
            halation = 0.08f,
            bloom = 0.06f,
            vignette = 0.32f,
            clarity = 0.28f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = -0.4f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Layered midday contrast with saturated primaries and deep ink shadows."
    )

    private fun zoneSilver() = CameraPreset(
        id = "builtin_zone_silver",
        name = "ZONE SILVER",
        subtitle = "Large-format B&W · Luminous Zone VIII skies",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFA1A1AA,
        paletteHex = listOf(0xFF09090B, 0xFF3F3F46, 0xFF71717A, 0xFFD4D4D8, 0xFFF4F4F5),
        grade = ColorGradeParams(
            exposureEv = -0.04f,
            contrast = 0.36f,
            highlights = -0.16f,
            shadows = -0.06f,
            whites = 0.22f,
            blacks = -0.22f,
            fade = 0.0f,
            highlightRolloff = 0.34f,
            monochrome = true,
            saturation = -1f,
            skinProtection = 0.0f,
            grainAmount = 0.10f,
            grainSize = 0.72f,
            halation = 0.04f,
            bloom = 0.02f,
            vignette = 0.28f,
            clarity = 0.42f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_4_3,
            defaultEvBias = -0.1f,
            frameStyle = FrameStyle.THIN_WHITE,
            burnDateStamp = false
        ),
        tasteSummary = "Sculpted fine-grain monochrome spanning rich shadows to textured whites."
    )

    private fun sodiumDusk() = CameraPreset(
        id = "builtin_sodium_dusk",
        name = "SODIUM DUSK",
        subtitle = "Late-night neon · Amber & humid emerald",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF10B981,
        paletteHex = listOf(0xFF071F1C, 0xFF0F766E, 0xFF10B981, 0xFFF59E0B, 0xFFEC4899),
        grade = ColorGradeParams(
            exposureEv = 0.04f,
            contrast = 0.28f,
            highlights = -0.26f,
            shadows = 0.18f,
            whites = 0.08f,
            blacks = -0.12f,
            fade = 0.05f,
            highlightRolloff = 0.52f,
            temperature = 0.24f,
            tint = -0.08f,
            vibrance = 0.20f,
            saturation = 0.06f,
            skinProtection = 0.35f,
            splitTone = SplitToneParams(
                shadowHueDeg = 162f,
                shadowStrength = 0.36f,
                highlightHueDeg = 36f,
                highlightStrength = 0.34f,
                balance = 0.06f
            ),
            hslBands = hsl(
                1 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.24f, luminance = 0.04f),
                2 to HslBandAdjustment(hueShiftDeg = -8f, saturation = 0.18f, luminance = 0.02f),
                3 to HslBandAdjustment(hueShiftDeg = 18f, saturation = -0.14f, luminance = -0.06f),
                4 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.22f, luminance = 0.04f),
                7 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.26f, luminance = 0.06f)
            ),
            grainAmount = 0.36f,
            grainSize = 1.28f,
            halation = 0.54f,
            bloom = 0.30f,
            vignette = 0.34f,
            clarity = 0.06f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_XPAN,
            defaultEvBias = -0.2f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Nocturnal street glow mixing emerald-teal shadows with sodium-vapor highlights."
    )

    private fun suburbMist() = CameraPreset(
        id = "builtin_suburb_mist",
        name = "SUBURB MIST",
        subtitle = "Foggy night calm · Pale teal & window amber",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF3898A8,
        paletteHex = listOf(0xFF162429, 0xFF2E4D56, 0xFF6B8F96, 0xFFCBBE9A, 0xFFE6C27A),
        grade = ColorGradeParams(
            exposureEv = -0.10f,
            contrast = -0.04f,
            highlights = -0.28f,
            shadows = 0.22f,
            whites = -0.08f,
            blacks = 0.14f,
            fade = 0.12f,
            highlightRolloff = 0.58f,
            temperature = -0.22f,
            tint = -0.10f,
            vibrance = -0.06f,
            saturation = -0.22f,
            skinProtection = 0.40f,
            splitTone = SplitToneParams(
                shadowHueDeg = 196f,
                shadowStrength = 0.32f,
                highlightHueDeg = 48f,
                highlightStrength = 0.20f,
                balance = -0.18f
            ),
            hslBands = hsl(
                2 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.12f, luminance = 0.06f),
                3 to HslBandAdjustment(hueShiftDeg = 10f, saturation = -0.28f, luminance = -0.04f),
                4 to HslBandAdjustment(hueShiftDeg = -6f, saturation = -0.16f, luminance = 0.02f),
                5 to HslBandAdjustment(hueShiftDeg = -10f, saturation = -0.20f, luminance = -0.08f)
            ),
            grainAmount = 0.28f,
            grainSize = 1.18f,
            halation = 0.24f,
            bloom = 0.34f,
            vignette = 0.36f,
            clarity = -0.22f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_16_9,
            defaultEvBias = -0.2f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Dreamy low-key fog haze with lifted teal blacks and soft glowing highlights."
    )

    private fun ochreAtlas() = CameraPreset(
        id = "builtin_ochre_atlas",
        name = "OCHRE ATLAS",
        subtitle = "Editorial travel · Terracotta, gold & cobalt",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFB45309,
        paletteHex = listOf(0xFF231F1D, 0xFF9A3412, 0xFFD97706, 0xFF1E40AF, 0xFFF3E4C9),
        grade = ColorGradeParams(
            exposureEv = 0.02f,
            contrast = 0.26f,
            highlights = -0.18f,
            shadows = 0.08f,
            whites = 0.12f,
            blacks = -0.10f,
            fade = 0.02f,
            highlightRolloff = 0.36f,
            temperature = 0.20f,
            tint = 0.05f,
            vibrance = 0.24f,
            saturation = 0.12f,
            skinProtection = 0.58f,
            splitTone = SplitToneParams(
                shadowHueDeg = 214f,
                shadowStrength = 0.14f,
                highlightHueDeg = 34f,
                highlightStrength = 0.24f,
                balance = 0.10f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = 2f, saturation = 0.22f, luminance = -0.06f),
                1 to HslBandAdjustment(hueShiftDeg = -2f, saturation = 0.20f, luminance = -0.02f),
                2 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.14f, luminance = 0.04f),
                3 to HslBandAdjustment(hueShiftDeg = -10f, saturation = -0.24f, luminance = -0.06f),
                5 to HslBandAdjustment(hueShiftDeg = -6f, saturation = 0.18f, luminance = -0.12f)
            ),
            grainAmount = 0.14f,
            grainSize = 0.86f,
            halation = 0.06f,
            bloom = 0.08f,
            vignette = 0.22f,
            clarity = 0.22f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_3_2,
            defaultEvBias = -0.1f,
            frameStyle = FrameStyle.NONE,
            burnDateStamp = false
        ),
        tasteSummary = "Rich reportage warmth pairing burnished earth tones with deep skies."
    )

    private fun harborPastel() = CameraPreset(
        id = "builtin_harbor_pastel",
        name = "HARBOR PASTEL",
        subtitle = "Coastal twilight · Sea-glass aqua & coral",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFF2DD4BF,
        paletteHex = listOf(0xFF2E4045, 0xFF5EEAD4, 0xFF99F6E4, 0xFFFDA4AF, 0xFFFFF1E6),
        grade = ColorGradeParams(
            exposureEv = 0.14f,
            contrast = -0.10f,
            highlights = -0.26f,
            shadows = 0.24f,
            whites = 0.02f,
            blacks = 0.08f,
            fade = 0.08f,
            highlightRolloff = 0.60f,
            temperature = 0.04f,
            tint = 0.10f,
            vibrance = 0.14f,
            saturation = -0.06f,
            skinProtection = 0.55f,
            splitTone = SplitToneParams(
                shadowHueDeg = 186f,
                shadowStrength = 0.20f,
                highlightHueDeg = 24f,
                highlightStrength = 0.24f,
                balance = 0.16f
            ),
            hslBands = hsl(
                0 to HslBandAdjustment(hueShiftDeg = 4f, saturation = -0.06f, luminance = 0.08f),
                1 to HslBandAdjustment(hueShiftDeg = -8f, saturation = 0.10f, luminance = 0.08f),
                4 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.18f, luminance = 0.08f),
                5 to HslBandAdjustment(hueShiftDeg = -12f, saturation = -0.12f, luminance = 0.06f),
                7 to HslBandAdjustment(hueShiftDeg = -4f, saturation = 0.10f, luminance = 0.06f)
            ),
            grainAmount = 0.12f,
            grainSize = 0.82f,
            halation = 0.10f,
            bloom = 0.22f,
            vignette = 0.12f,
            clarity = -0.16f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_4_3,
            defaultEvBias = 0.2f,
            frameStyle = FrameStyle.THIN_WHITE,
            burnDateStamp = false
        ),
        tasteSummary = "Airy color-field dusk balance with luminous aquas and peach highlights."
    )

    private fun alleyBeam() = CameraPreset(
        id = "builtin_alley_beam",
        name = "ALLEY BEAM",
        subtitle = "Chiaroscuro B&W · Velvet dark & sun shaft",
        source = PresetSource.BUILT_IN,
        accentColorHex = 0xFFE4E4E7,
        paletteHex = listOf(0xFF050506, 0xFF18181B, 0xFF52525B, 0xFFE4E4E7, 0xFFFFFFFF),
        grade = ColorGradeParams(
            exposureEv = -0.12f,
            contrast = 0.56f,
            highlights = 0.14f,
            shadows = -0.34f,
            whites = 0.28f,
            blacks = -0.30f,
            fade = 0.02f,
            highlightRolloff = 0.42f,
            monochrome = true,
            saturation = -1f,
            skinProtection = 0.0f,
            grainAmount = 0.28f,
            grainSize = 1.12f,
            halation = 0.22f,
            bloom = 0.18f,
            vignette = 0.46f,
            clarity = 0.34f
        ),
        cameraSettings = BurnInCameraSettings(
            aspectRatio = AspectRatioMode.RATIO_1_1,
            defaultEvBias = -0.4f,
            frameStyle = FrameStyle.FILM_BORDER,
            burnDateStamp = false
        ),
        tasteSummary = "High-drama geometric monochrome with deep velvet shadows and glowing rim light."
    )
}
