package com.veryinterestingcam.app.color

import com.veryinterestingcam.app.model.BurnInCameraSettings
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.HslBandAdjustment
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.model.SplitToneParams
import com.veryinterestingcam.app.model.TasteAnalysisResult
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Extracts a unified, editable CameraPreset representing the user's editing taste
 * from 1 to 5 edited photos picked from their phone gallery.
 */
object MultiPhotoTasteExtractor {

    private data class PhotoStats(
        val exposureEv: Float,
        val contrast: Float,
        val shadows: Float,
        val highlights: Float,
        val whites: Float,
        val blacks: Float,
        val fade: Float,
        val temperature: Float,
        val tint: Float,
        val saturation: Float,
        val vibrance: Float,
        val monochrome: Boolean,
        val shadowVecA: Float,
        val shadowVecB: Float,
        val highlightVecA: Float,
        val highlightVecB: Float,
        val grainAmount: Float,
        val vignette: Float,
        val halation: Float,
        val highlightRolloff: Float,
        val bloom: Float,
        val hslHueSum: FloatArray,
        val hslSatSum: FloatArray,
        val hslLumSum: FloatArray,
        val hslWeight: FloatArray,
        val labSamples: FloatArray // flattened L, a, b triples for palette clustering
    )

    fun analyze(
        photos: List<RgbImage>,
        presetName: String = "My Taste",
        maxAnalysisDim: Int = 256,
        generateLut: Boolean = true
    ): TasteAnalysisResult {
        require(photos.isNotEmpty()) { "At least 1 photo is required for taste analysis" }
        val activePhotos = photos.take(5).map { it.resizedMaxDim(maxAnalysisDim) }
        val statsList = activePhotos.map { analyzeSingle(it) }

        val monoVotes = statsList.count { it.monochrome }
        val isMonochrome = monoVotes > statsList.size / 2

        val avgFade = statsList.map { it.fade }.average().toFloat().coerceIn(0f, 0.35f)
        val avgExposure = robustMean(statsList.map { it.exposureEv }).coerceIn(-1.2f, 1.2f)
        val avgContrast = robustMean(statsList.map { it.contrast }).coerceIn(-0.8f, 0.8f)
        val avgShadows = robustMean(statsList.map { it.shadows }).coerceIn(-0.8f, 0.8f)
        val avgHighlights = robustMean(statsList.map { it.highlights }).coerceIn(-0.8f, 0.8f)
        val avgWhites = robustMean(statsList.map { it.whites }).coerceIn(-0.6f, 0.6f)
        val avgBlacks = robustMean(statsList.map { it.blacks }).coerceIn(-0.6f, 0.6f)

        val avgTemp = if (isMonochrome) 0f else robustMean(statsList.map { it.temperature }).coerceIn(-0.85f, 0.85f)
        val avgTint = if (isMonochrome) 0f else robustMean(statsList.map { it.tint }).coerceIn(-0.65f, 0.65f)
        val avgSat = if (isMonochrome) -1f else robustMean(statsList.map { it.saturation }).coerceIn(-0.75f, 0.75f)
        val avgVib = if (isMonochrome) 0f else robustMean(statsList.map { it.vibrance }).coerceIn(-0.5f, 0.6f)

        val avgShA = if (isMonochrome) 0f else statsList.map { it.shadowVecA }.average().toFloat()
        val avgShB = if (isMonochrome) 0f else statsList.map { it.shadowVecB }.average().toFloat()
        val avgHiA = if (isMonochrome) 0f else statsList.map { it.highlightVecA }.average().toFloat()
        val avgHiB = if (isMonochrome) 0f else statsList.map { it.highlightVecB }.average().toFloat()

        val shMag = hypot(avgShA, avgShB)
        val hiMag = hypot(avgHiA, avgHiB)
        val splitTone = SplitToneParams(
            shadowHueDeg = if (shMag > 0.008f) oklabAbToHslHueDeg(avgShA, avgShB) else 205f,
            shadowStrength = if (isMonochrome) 0f else ((shMag - 0.006f) * 8.5f).coerceIn(0f, 0.75f),
            highlightHueDeg = if (hiMag > 0.008f) oklabAbToHslHueDeg(avgHiA, avgHiB) else 42f,
            highlightStrength = if (isMonochrome) 0f else ((hiMag - 0.006f) * 8.5f).coerceIn(0f, 0.75f),
            balance = 0f
        )

        // Aggregate evidence-weighted 8-band HSL shifts
        val bandCount = HslBandAdjustment.BAND_COUNT
        val hslBands = List(bandCount) { b ->
            if (isMonochrome) {
                HslBandAdjustment()
            } else {
                var wSum = 0f
                var hSum = 0f
                var sSum = 0f
                var lSum = 0f
                for (st in statsList) {
                    wSum += st.hslWeight[b]
                    hSum += st.hslHueSum[b]
                    sSum += st.hslSatSum[b]
                    lSum += st.hslLumSum[b]
                }
                if (wSum > 18f) {
                    // Gently pull shifts back toward zero when evidence is moderate
                    val confidence = ColorSpaces.smoothstep(18f, 180f, wSum)
                    HslBandAdjustment(
                        hueShiftDeg = ((hSum / wSum) * confidence * 0.65f).coerceIn(-22f, 22f),
                        saturation = ((sSum / wSum) * confidence * 0.85f).coerceIn(-0.6f, 0.6f),
                        luminance = ((lSum / wSum) * confidence * 0.55f).coerceIn(-0.4f, 0.4f)
                    )
                } else {
                    HslBandAdjustment()
                }
            }
        }

        val avgGrain = robustMean(statsList.map { it.grainAmount }).coerceIn(0f, 0.85f)
        val avgVignette = robustMean(statsList.map { it.vignette }).coerceIn(0f, 0.75f)
        val avgHalation = robustMean(statsList.map { it.halation }).coerceIn(0f, 0.75f)
        val avgRolloff = robustMean(statsList.map { it.highlightRolloff }).coerceIn(0.15f, 0.80f)
        val avgBloom = robustMean(statsList.map { it.bloom }).coerceIn(0f, 0.35f)
        val clarityEst = (avgContrast * 0.42f - avgFade * 0.65f).coerceIn(-0.4f, 0.55f)

        val grade = ColorGradeParams(
            exposureEv = avgExposure,
            contrast = avgContrast,
            highlights = avgHighlights,
            shadows = avgShadows,
            whites = avgWhites,
            blacks = avgBlacks,
            fade = avgFade,
            highlightRolloff = avgRolloff,
            temperature = avgTemp,
            tint = avgTint,
            vibrance = avgVib,
            saturation = avgSat,
            monochrome = isMonochrome,
            splitTone = splitTone,
            hslBands = hslBands,
            grainAmount = avgGrain,
            grainSize = if (avgGrain > 0.35f) 1.2f else 0.95f,
            halation = avgHalation,
            bloom = avgBloom,
            vignette = avgVignette,
            clarity = clarityEst,
            lutStrength = 0f // Pure parametric grade by default so every knob in Preset Lab stays live!
        ).normalized()

        // Palette via deterministic OKLab k-means++
        val combinedSamples = mergeLabSamples(statsList.map { it.labSamples }, maxTotal = 2400)
        val paletteHex = extractOklabPalette(combinedSamples, k = 5)

        val consistency = computeConsistencyScore(statsList)
        val tags = buildStyleTags(grade, isMonochrome, statsList.size)
        val curvePreview = ToneCurveEvaluator.sampleCurvePreview(grade, samples = 32)
        val accentHex = pickAccentColor(paletteHex, isMonochrome)

        val summary = buildString {
            append(if (statsList.size == 1) "Single-reference" else "${statsList.size}-photo")
            append(" taste profile · ")
            append(tags.take(3).joinToString(" · "))
        }

        val cleanName = presetName.trim().ifEmpty { "My Taste" }
        val preset = CameraPreset(
            id = "taste_${UUID.randomUUID().toString().take(8)}",
            name = cleanName.uppercase(),
            subtitle = if (statsList.size == 1) "Learned from 1 edited photo" else "Blended from ${statsList.size} edited photos",
            source = PresetSource.TASTE_PROFILE,
            accentColorHex = accentHex,
            paletteHex = paletteHex,
            grade = grade,
            cameraSettings = BurnInCameraSettings(),
            createdAtEpochMs = System.currentTimeMillis(),
            tasteSummary = summary
        )

        val lut = if (generateLut) Lut3DGenerator.generateFromGrade(grade, size = 17, title = cleanName) else null

        return TasteAnalysisResult(
            preset = preset,
            lut3DData = lut?.data,
            lutSize = lut?.size ?: 0,
            consistencyScore = consistency,
            photoCount = statsList.size,
            styleTags = tags,
            toneCurvePreview = curvePreview,
            paletteHex = paletteHex
        )
    }

    private fun analyzeSingle(img: RgbImage): PhotoStats {
        val w = img.width
        val h = img.height
        val totalPixels = w * h
        val lumas = FloatArray(totalPixels)

        val lab = FloatArray(3)
        val hsl = FloatArray(3)

        var clampedASum = 0.0
        var clampedBSum = 0.0
        var l2ASum = 0.0
        var l2BSum = 0.0
        var l2WeightSum = 0.0

        var shASum = 0.0
        var shBSum = 0.0
        var shCount = 0

        var hiASum = 0.0
        var hiBSum = 0.0
        var hiCount = 0

        val chromas = ArrayList<Float>(totalPixels / 2 + 1)

        var ptr = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = img.rgb[ptr]
                val g = img.rgb[ptr + 1]
                val b = img.rgb[ptr + 2]
                val lum = ColorSpaces.luma709(r, g, b)
                lumas[y * w + x] = lum

                ColorSpaces.srgbToOklab(r, g, b, lab)
                val L = lab[0]
                val a = lab[1]
                val bk = lab[2]
                val chroma = hypot(a, bk)

                val ca = a.coerceIn(-0.12f, 0.12f)
                val cb = bk.coerceIn(-0.12f, 0.12f)
                clampedASum += ca
                clampedBSum += cb
                val wL2 = (L * L).toDouble()
                l2ASum += ca * wL2
                l2BSum += cb * wL2
                l2WeightSum += wL2

                if ((x + y) % 2 == 0) {
                    chromas.add(chroma)
                }

                if (L in 0.06f..0.32f) {
                    shASum += a
                    shBSum += bk
                    shCount++
                } else if (L in 0.72f..0.96f) {
                    hiASum += a
                    hiBSum += bk
                    hiCount++
                }

                ptr += 3
            }
        }

        val sortedLuma = lumas.copyOf().also { it.sort() }
        val p01 = percentile(sortedLuma, 0.01f)
        val p05 = percentile(sortedLuma, 0.05f)
        val p15 = percentile(sortedLuma, 0.15f)
        val p50 = percentile(sortedLuma, 0.50f)
        val p85 = percentile(sortedLuma, 0.85f)
        val p90 = percentile(sortedLuma, 0.90f)
        val p95 = percentile(sortedLuma, 0.95f)
        val p99 = percentile(sortedLuma, 0.99f)

        val sortedChroma = chromas.toFloatArray().also { it.sort() }
        val meanChroma = if (sortedChroma.isNotEmpty()) sortedChroma.average().toFloat() else 0f
        val p90Chroma = if (sortedChroma.isNotEmpty()) percentile(sortedChroma, 0.90f) else 0f
        val isMono = p90Chroma < 0.028f && meanChroma < 0.018f

        // Tone & Fade estimation
        val fade = ((p01 - 0.02f) * 1.15f).coerceIn(0f, 0.32f)
        val exposureEv = ((p50 - 0.48f) * 1.9f).coerceIn(-0.9f, 0.9f)
        val spread = (p95 - p05).coerceIn(0.15f, 1.0f)
        val contrast = ((spread - 0.76f) * 1.85f).coerceIn(-0.7f, 0.75f)
        val blacks = ((p05 - 0.08f) * 2.2f - fade * 1.4f).coerceIn(-0.55f, 0.55f)
        val whites = ((p95 - 0.90f) * 2.5f).coerceIn(-0.5f, 0.5f)
        val shadows = (((p15 - fade) - 0.20f) * 1.8f).coerceIn(-0.6f, 0.6f)
        val highlights = ((p85 - 0.78f) * 1.8f).coerceIn(-0.6f, 0.6f)

        // Upper-tail highlight shoulder estimator for filmic roll-off & subtle Pro-Mist bloom
        val upperSpan = (p99 - p90).coerceAtLeast(0.001f)
        val midSpan = (p90 - p50).coerceAtLeast(0.05f)
        val tailRatio = upperSpan / midSpan
        val highlightRolloff = if (tailRatio < 0.28f && p99 < 0.985f) {
            (0.42f + (0.28f - tailRatio) * 1.4f).coerceIn(0.42f, 0.72f)
        } else {
            (0.22f + (0.45f - tailRatio.coerceIn(0f, 0.45f)) * 0.45f).coerceIn(0.22f, 0.46f)
        }
        val bloomEst = if (!isMono && highlightRolloff >= 0.48f && fade > 0.04f) {
            ((highlightRolloff - 0.42f) * 0.7f + fade * 0.6f).coerceIn(0f, 0.28f)
        } else {
            0f
        }

        // Soft-clamped Gray-World + luminance^2 Shades-of-Gray white-balance estimator
        val clampedA = (clampedASum / totalPixels).toFloat()
        val clampedB = (clampedBSum / totalPixels).toFloat()
        val l2A = if (l2WeightSum > 1e-4) (l2ASum / l2WeightSum).toFloat() else clampedA
        val l2B = if (l2WeightSum > 1e-4) (l2BSum / l2WeightSum).toFloat() else clampedB

        val midA = clampedA * 0.70f + l2A * 0.30f
        val midB = clampedB * 0.70f + l2B * 0.30f
        val temperature = (midB * 14.0f).coerceIn(-0.85f, 0.85f)
        val tint = (midA * 12.0f).coerceIn(-0.65f, 0.65f)

        // Split tone vectors relative to midtone cast
        val shA = if (shCount > 20) (shASum / shCount).toFloat() - midA * 0.6f else 0f
        val shB = if (shCount > 20) (shBSum / shCount).toFloat() - midB * 0.6f else 0f
        val hiA = if (hiCount > 20) (hiASum / hiCount).toFloat() - midA * 0.6f else 0f
        val hiB = if (hiCount > 20) (hiBSum / hiCount).toFloat() - midB * 0.6f else 0f

        // Global saturation / vibrance relative to natural baseline OKLab chroma (~0.082)
        val sat = ((meanChroma - 0.082f) * 7.0f).coerceIn(-0.7f, 0.7f)
        val vib = (((p90Chroma - meanChroma) - 0.075f) * 4.2f).coerceIn(-0.4f, 0.55f)

        // 8-band selective HSL deviation
        val bandCount = HslBandAdjustment.BAND_COUNT
        val hslHueSum = FloatArray(bandCount)
        val hslSatSum = FloatArray(bandCount)
        val hslLumSum = FloatArray(bandCount)
        val hslWeight = FloatArray(bandCount)
        val centers = HslBandAdjustment.BAND_CENTERS_DEG
        val baselineSat = (0.34f + sat * 0.25f).coerceIn(0.18f, 0.65f)

        if (!isMono) {
            ptr = 0
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val r = img.rgb[ptr]
                    val g = img.rgb[ptr + 1]
                    val b = img.rgb[ptr + 2]
                    ColorSpaces.rgbToHsl(r, g, b, hsl)
                    val s = hsl[1]
                    val l = hsl[2]
                    if (s > 0.14f && l in 0.08f..0.92f) {
                        var bestBand = 0
                        var bestDist = 360f
                        for (bi in 0 until bandCount) {
                            val d = abs(ColorSpaces.hueDiffDeg(hsl[0], centers[bi]))
                            if (d < bestDist) {
                                bestDist = d
                                bestBand = bi
                            }
                        }
                        if (bestDist <= 38f) {
                            val wPix = (s - 0.10f).coerceIn(0.05f, 0.9f)
                            hslHueSum[bestBand] += ColorSpaces.hueDiffDeg(hsl[0], centers[bestBand]) * wPix
                            hslSatSum[bestBand] += (s - baselineSat) * wPix
                            hslLumSum[bestBand] += (l - 0.5f) * wPix
                            hslWeight[bestBand] += wPix
                        }
                    }
                    ptr += 3
                }
            }
        }

        // Grain estimation via 3x3 Laplacian in flat low-gradient areas
        val grainAmount = estimateGrain(lumas, w, h)

        // Optical vignette estimation (corners vs center)
        val vignette = estimateVignette(lumas, w, h)

        // Red-orange highlight halation spillover proxy
        val halation = if (isMono) 0f else estimateHalation(img, lumas)

        // Subsample OKLab pixels for k-means++ palette clustering
        val targetSamples = 480
        val step = max(1, totalPixels / targetSamples)
        val labList = ArrayList<Float>(targetSamples * 3 + 12)
        for (idx in 0 until totalPixels step step) {
            val pi = idx * 3
            ColorSpaces.srgbToOklab(img.rgb[pi], img.rgb[pi + 1], img.rgb[pi + 2], lab)
            labList.add(lab[0])
            labList.add(lab[1])
            labList.add(lab[2])
        }

        return PhotoStats(
            exposureEv = exposureEv,
            contrast = contrast,
            shadows = shadows,
            highlights = highlights,
            whites = whites,
            blacks = blacks,
            fade = fade,
            temperature = temperature,
            tint = tint,
            saturation = sat,
            vibrance = vib,
            monochrome = isMono,
            shadowVecA = shA,
            shadowVecB = shB,
            highlightVecA = hiA,
            highlightVecB = hiB,
            grainAmount = grainAmount,
            vignette = vignette,
            halation = halation,
            highlightRolloff = highlightRolloff,
            bloom = bloomEst,
            hslHueSum = hslHueSum,
            hslSatSum = hslSatSum,
            hslLumSum = hslLumSum,
            hslWeight = hslWeight,
            labSamples = labList.toFloatArray()
        )
    }

    internal fun estimateGrain(luma: FloatArray, w: Int, h: Int): Float {
        if (w < 4 || h < 4) return 0f
        var sumAbsLap = 0.0
        var count = 0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = luma[row + x]
                val gx = abs(luma[row + x + 1] - luma[row + x - 1])
                val gy = abs(luma[(y + 1) * w + x] - luma[(y - 1) * w + x])
                // Only inspect flat low-gradient areas so sharp edges aren't mistaken for film grain
                if (gx + gy < 0.065f) {
                    val lap = abs(
                        4f * c - luma[row + x - 1] - luma[row + x + 1] -
                            luma[(y - 1) * w + x] - luma[(y + 1) * w + x]
                    )
                    sumAbsLap += lap
                    count++
                }
            }
        }
        if (count < 40) return 0.08f
        val meanLap = (sumAbsLap / count).toFloat()
        // Smooth images typically have meanLap < 0.012; strong grain sits around 0.04..0.11
        return ((meanLap - 0.011f) / 0.085f).coerceIn(0f, 0.85f)
    }

    internal fun estimateVignette(luma: FloatArray, w: Int, h: Int): Float {
        val cx = (w - 1) * 0.5f
        val cy = (h - 1) * 0.5f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)
        var centerSum = 0.0
        var centerCount = 0
        var cornerSum = 0.0
        var cornerCount = 0

        for (y in 0 until h) {
            for (x in 0 until w) {
                val rNorm = hypot(x - cx, y - cy) / maxR
                val v = luma[y * w + x]
                if (rNorm < 0.42f) {
                    centerSum += v
                    centerCount++
                } else if (rNorm > 0.72f) {
                    cornerSum += v
                    cornerCount++
                }
            }
        }
        if (centerCount < 10 || cornerCount < 10) return 0f
        val centerMean = (centerSum / centerCount).toFloat().coerceAtLeast(0.05f)
        val cornerMean = (cornerSum / cornerCount).toFloat()
        val drop = (centerMean - cornerMean) / centerMean
        return ((drop - 0.06f) * 1.45f).coerceIn(0f, 0.75f)
    }

    private fun estimateHalation(img: RgbImage, lumas: FloatArray): Float {
        val w = img.width
        val h = img.height
        if (w < 6 || h < 6) return 0f
        var warmHalo = 0.0
        var brightNeighbors = 0
        for (y in 2 until h - 2 step 2) {
            for (x in 2 until w - 2 step 2) {
                val l = lumas[y * w + x]
                if (l > 0.90f) {
                    // Check ring pixels 2px away for warm red dominance
                    val offsets = intArrayOf(-2, 0, 2, 0, 0, -2, 0, 2)
                    for (k in offsets.indices step 2) {
                        val nx = x + offsets[k]
                        val ny = y + offsets[k + 1]
                        val nl = lumas[ny * w + nx]
                        if (nl in 0.42f..0.88f) {
                            val r = img.getR(nx, ny)
                            val b = img.getB(nx, ny)
                            warmHalo += max(0f, r - b)
                            brightNeighbors++
                        }
                    }
                }
            }
        }
        if (brightNeighbors < 24) return 0f
        val ratio = (warmHalo / brightNeighbors).toFloat()
        return ((ratio - 0.14f) * 1.6f).coerceIn(0f, 0.72f)
    }

    private fun oklabAbToHslHueDeg(a: Float, b: Float): Float {
        val outRgb = FloatArray(3)
        val outHsl = FloatArray(3)
        val mag = hypot(a, b).coerceAtLeast(1e-4f)
        val scale = 0.08f / mag
        ColorSpaces.oklabToSrgb(0.65f, a * scale, b * scale, outRgb)
        ColorSpaces.rgbToHsl(outRgb[0], outRgb[1], outRgb[2], outHsl)
        return outHsl[0]
    }

    private fun robustMean(values: List<Float>): Float {
        if (values.size <= 2) return values.average().toFloat()
        val sorted = values.sorted()
        // Mildly down-weight extremes for 4-5 photo selections
        return if (sorted.size >= 4) {
            var sum = 0f
            var wSum = 0f
            for (i in sorted.indices) {
                val w = if (i == 0 || i == sorted.lastIndex) 0.6f else 1.0f
                sum += sorted[i] * w
                wSum += w
            }
            sum / wSum
        } else {
            sorted.average().toFloat()
        }
    }

    private fun computeConsistencyScore(stats: List<PhotoStats>): Float {
        if (stats.size <= 1) return 100f
        val tempStd = stdDev(stats.map { it.temperature })
        val contrastStd = stdDev(stats.map { it.contrast })
        val satStd = stdDev(stats.map { it.saturation })
        val fadeStd = stdDev(stats.map { it.fade })
        val shAStd = stdDev(stats.map { it.shadowVecA })
        val shBStd = stdDev(stats.map { it.shadowVecB })
        val divergence = tempStd * 1.1f + contrastStd * 1.0f + satStd * 1.0f +
            fadeStd * 2.2f + (shAStd + shBStd) * 4.0f
        return (100f - divergence * 62f).coerceIn(22f, 99f)
    }

    private fun stdDev(values: List<Float>): Float {
        if (values.size <= 1) return 0f
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        return sqrt(variance).toFloat()
    }

    private fun percentile(sorted: FloatArray, p: Float): Float {
        if (sorted.isEmpty()) return 0f
        val idx = (p.coerceIn(0f, 1f) * (sorted.size - 1)).toInt()
        return sorted[idx]
    }

    private fun mergeLabSamples(list: List<FloatArray>, maxTotal: Int): FloatArray {
        val totalPts = list.sumOf { it.size / 3 }
        if (totalPts <= 0) return floatArrayOf(0.5f, 0f, 0f)
        val stride = max(1, totalPts / maxTotal)
        val out = ArrayList<Float>(min(totalPts, maxTotal) * 3 + 12)
        var counter = 0
        for (arr in list) {
            var i = 0
            while (i + 2 < arr.size) {
                if (counter % stride == 0) {
                    out.add(arr[i])
                    out.add(arr[i + 1])
                    out.add(arr[i + 2])
                }
                counter++
                i += 3
            }
        }
        return out.toFloatArray()
    }

    /**
     * Deterministic OKLab k-means++ palette extraction sorted dark -> bright.
     */
    internal fun extractOklabPalette(labSamples: FloatArray, k: Int = 5): List<Long> {
        val n = labSamples.size / 3
        if (n < k) {
            return listOf(0xFF1A1C20, 0xFF474E59, 0xFF8C929E, 0xFFCFC8BA, 0xFFFF5420)
        }

        val cL = FloatArray(k)
        val cA = FloatArray(k)
        val cB = FloatArray(k)

        // Seed 0: middle sample (deterministic across runs)
        val seed0 = n / 2
        cL[0] = labSamples[seed0 * 3]
        cA[0] = labSamples[seed0 * 3 + 1]
        cB[0] = labSamples[seed0 * 3 + 2]

        // Farthest-point deterministic k-means++ initialization
        for (ci in 1 until k) {
            var bestIdx = 0
            var bestDist = -1f
            for (i in 0 until n) {
                val L = labSamples[i * 3]
                val a = labSamples[i * 3 + 1]
                val b = labSamples[i * 3 + 2]
                var minD = Float.MAX_VALUE
                for (prev in 0 until ci) {
                    val d = (L - cL[prev]) * (L - cL[prev]) +
                        (a - cA[prev]) * (a - cA[prev]) +
                        (b - cB[prev]) * (b - cB[prev])
                    if (d < minD) minD = d
                }
                if (minD > bestDist) {
                    bestDist = minD
                    bestIdx = i
                }
            }
            cL[ci] = labSamples[bestIdx * 3]
            cA[ci] = labSamples[bestIdx * 3 + 1]
            cB[ci] = labSamples[bestIdx * 3 + 2]
        }

        val sumL = FloatArray(k)
        val sumA = FloatArray(k)
        val sumB = FloatArray(k)
        val count = IntArray(k)

        repeat(8) {
            sumL.fill(0f)
            sumA.fill(0f)
            sumB.fill(0f)
            count.fill(0)

            for (i in 0 until n) {
                val L = labSamples[i * 3]
                val a = labSamples[i * 3 + 1]
                val b = labSamples[i * 3 + 2]
                var bestC = 0
                var bestD = Float.MAX_VALUE
                for (ci in 0 until k) {
                    val d = (L - cL[ci]) * (L - cL[ci]) +
                        (a - cA[ci]) * (a - cA[ci]) +
                        (b - cB[ci]) * (b - cB[ci])
                    if (d < bestD) {
                        bestD = d
                        bestC = ci
                    }
                }
                sumL[bestC] += L
                sumA[bestC] += a
                sumB[bestC] += b
                count[bestC]++
            }

            for (ci in 0 until k) {
                if (count[ci] > 0) {
                    cL[ci] = sumL[ci] / count[ci]
                    cA[ci] = sumA[ci] / count[ci]
                    cB[ci] = sumB[ci] / count[ci]
                }
            }
        }

        val outRgb = FloatArray(3)
        return (0 until k)
            .sortedBy { cL[it] }
            .map { ci ->
                ColorSpaces.oklabToSrgb(cL[ci], cA[ci], cB[ci], outRgb)
                ColorSpaces.packRgbHex(outRgb[0], outRgb[1], outRgb[2])
            }
    }

    private fun pickAccentColor(palette: List<Long>, monochrome: Boolean): Long {
        if (monochrome) return 0xFFD4D4D8
        var best = palette.lastOrNull() ?: 0xFFFF5420
        var bestChroma = -1f
        val lab = FloatArray(3)
        for (hex in palette) {
            val r = ((hex shr 16) and 0xFF) / 255f
            val g = ((hex shr 8) and 0xFF) / 255f
            val b = (hex and 0xFF) / 255f
            ColorSpaces.srgbToOklab(r, g, b, lab)
            val c = hypot(lab[1], lab[2])
            if (lab[0] in 0.30f..0.85f && c > bestChroma) {
                bestChroma = c
                best = hex
            }
        }
        return if (bestChroma > 0.04f) best else 0xFFFF5420
    }

    private fun buildStyleTags(grade: ColorGradeParams, monochrome: Boolean, count: Int): List<String> {
        val tags = ArrayList<String>()
        if (count == 1) tags.add("SINGLE REF")
        if (monochrome) {
            tags.add("MONOCHROME")
        } else {
            if (grade.temperature > 0.14f) tags.add("WARM TONES")
            else if (grade.temperature < -0.14f) tags.add("COOL CAST")
            if (grade.saturation < -0.16f) tags.add("MUTED PALETTE")
            else if (grade.saturation > 0.16f || grade.vibrance > 0.22f) tags.add("VIVID COLOR")
        }
        if (grade.fade > 0.06f) tags.add("FADED BLACKS")
        if (grade.highlightRolloff >= 0.48f) tags.add("FILMIC ROLLOFF")
        if (grade.contrast > 0.18f) tags.add("HIGH CONTRAST")
        else if (grade.contrast < -0.15f) tags.add("SOFT CONTRAST")
        if (grade.splitTone.shadowStrength > 0.18f) {
            val shHue = grade.splitTone.shadowHueDeg
            tags.add(
                when {
                    shHue in 150f..225f -> "TEAL SHADOWS"
                    shHue in 225f..290f -> "BLUE SHADOWS"
                    shHue in 80f..150f -> "OLIVE SHADOWS"
                    else -> "WARM SHADOWS"
                }
            )
        }
        if (grade.grainAmount > 0.22f) tags.add("FILM GRAIN")
        if (grade.vignette > 0.22f) tags.add("VIGNETTE")
        if (grade.halation > 0.22f) tags.add("HALATION")
        if (tags.isEmpty()) tags.add("BALANCED NATURAL")
        return tags.take(6)
    }
}
