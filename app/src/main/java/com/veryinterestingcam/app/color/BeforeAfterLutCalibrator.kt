package com.veryinterestingcam.app.color

import com.veryinterestingcam.app.model.BeforeAfterCalibrationResult
import com.veryinterestingcam.app.model.BurnInCameraSettings
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.PresetSource
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Fits an exact 3D LUT + residual film optics (grain/vignette delta) from a Before / After photo pair.
 *
 * Pipeline:
 * 1. Aspect-align and downsample both images to identical dimensions (<= 256px).
 * 2. Compute luminance Pearson correlation to flag mismatched scenes.
 * 3. Fit global ridge-regularized 3x4 affine RGB transform.
 * 4. Fit per-channel monotone residual curves on top of the affine prediction (captures strong S-curves & matte fades).
 * 5. Splat local 3D residuals onto a lutSize^3 lattice with trilinear weights + Bayesian shrinkage.
 * 6. Run 12 iterations of 3D Jacobi Laplacian diffusion anchored by strongly observed nodes.
 * 7. Measure residual vignette & grain delta and compute PSNR, Mean ΔE (OKLab), and gamut coverage.
 */
object BeforeAfterLutCalibrator {

    fun calibrate(
        beforeRaw: RgbImage,
        afterRaw: RgbImage,
        presetName: String = "Matched LUT",
        lutSize: Int = 17,
        maxAnalysisDim: Int = 256
    ): BeforeAfterCalibrationResult {
        val beforeAspect = beforeRaw.width.toFloat() / beforeRaw.height.toFloat()
        val afterAspect = afterRaw.width.toFloat() / afterRaw.height.toFloat()
        val sharedAspect = min(beforeAspect, afterAspect).coerceIn(0.4f, 2.5f)

        val beforeCropped = beforeRaw.centerCropToAspect(sharedAspect).resizedMaxDim(maxAnalysisDim)
        val afterCropped = afterRaw.centerCropToAspect(sharedAspect)
            .resizeTo(beforeCropped.width, beforeCropped.height)

        val w = beforeCropped.width
        val h = beforeCropped.height
        val n = w * h

        val beforeLuma = FloatArray(n)
        val afterLuma = FloatArray(n)
        for (i in 0 until n) {
            val p = i * 3
            beforeLuma[i] = ColorSpaces.luma709(beforeCropped.rgb[p], beforeCropped.rgb[p + 1], beforeCropped.rgb[p + 2])
            afterLuma[i] = ColorSpaces.luma709(afterCropped.rgb[p], afterCropped.rgb[p + 1], afterCropped.rgb[p + 2])
        }

        val corr = pearsonCorrelation(beforeLuma, afterLuma)
        val warning = when {
            corr < 0.25f -> "Photos look like very different scenes (corr ${(corr * 100).toInt()}%) — LUT match may be rough."
            corr < 0.48f -> "Low alignment correlation (${(corr * 100).toInt()}%) — try matching crops of the same photo."
            else -> null
        }

        // Subsample for fast global affine + curve fitting (up to 16k samples)
        val stride = max(1, n / 16000)
        val sampleCount = (n + stride - 1) / stride
        val srcR = FloatArray(sampleCount)
        val srcG = FloatArray(sampleCount)
        val srcB = FloatArray(sampleCount)
        val dstR = FloatArray(sampleCount)
        val dstG = FloatArray(sampleCount)
        val dstB = FloatArray(sampleCount)

        var sIdx = 0
        var i = 0
        while (i < n && sIdx < sampleCount) {
            val p = i * 3
            srcR[sIdx] = beforeCropped.rgb[p]
            srcG[sIdx] = beforeCropped.rgb[p + 1]
            srcB[sIdx] = beforeCropped.rgb[p + 2]
            dstR[sIdx] = afterCropped.rgb[p]
            dstG[sIdx] = afterCropped.rgb[p + 1]
            dstB[sIdx] = afterCropped.rgb[p + 2]
            sIdx++
            i += stride
        }
        val actualSamples = sIdx

        // Step 3: Ridge-regularized 3x4 affine RGB matrix (r' = w0*r + w1*g + w2*b + w3)
        val matR = fitAffineChannel(srcR, srcG, srcB, dstR, actualSamples)
        val matG = fitAffineChannel(srcR, srcG, srcB, dstG, actualSamples)
        val matB = fitAffineChannel(srcR, srcG, srcB, dstB, actualSamples)

        val affR = FloatArray(actualSamples)
        val affG = FloatArray(actualSamples)
        val affB = FloatArray(actualSamples)
        for (k in 0 until actualSamples) {
            affR[k] = applyAffine(matR, srcR[k], srcG[k], srcB[k])
            affG[k] = applyAffine(matG, srcR[k], srcG[k], srcB[k])
            affB[k] = applyAffine(matB, srcR[k], srcG[k], srcB[k])
        }

        // Step 4: Smooth monotone per-channel residual curves (captures S-curves, fade, split channel curves)
        val curveR = ToneCurveEvaluator.fitMonotoneChannelCurve(affR, dstR, knotCount = 13)
        val curveG = ToneCurveEvaluator.fitMonotoneChannelCurve(affG, dstG, knotCount = 13)
        val curveB = ToneCurveEvaluator.fitMonotoneChannelCurve(affB, dstB, knotCount = 13)

        fun predictBaseline(r: Float, g: Float, b: Float, out: FloatArray) {
            val ar = applyAffine(matR, r, g, b)
            val ag = applyAffine(matG, r, g, b)
            val ab = applyAffine(matB, r, g, b)
            out[0] = curveR.evaluate(ar)
            out[1] = curveG.evaluate(ag)
            out[2] = curveB.evaluate(ab)
        }

        // Step 5: Initialize base 3D LUT with global baseline prediction
        val nodeCount = lutSize * lutSize * lutSize
        val baseLut = FloatArray(nodeCount * 3)
        val denom = max(1, lutSize - 1).toFloat()
        val tmp = FloatArray(3)
        var ptr = 0
        for (bi in 0 until lutSize) {
            val b = bi / denom
            for (gi in 0 until lutSize) {
                val g = gi / denom
                for (ri in 0 until lutSize) {
                    val r = ri / denom
                    predictBaseline(r, g, b, tmp)
                    baseLut[ptr++] = tmp[0]
                    baseLut[ptr++] = tmp[1]
                    baseLut[ptr++] = tmp[2]
                }
            }
        }

        // Splat local residuals onto the 8 surrounding lattice corners via trilinear weights
        val resSum = FloatArray(nodeCount * 3)
        val resWeight = FloatArray(nodeCount)
        val maxIdx = (lutSize - 1).toFloat()

        for (px in 0 until n) {
            val p = px * 3
            val sr = beforeCropped.rgb[p].coerceIn(0f, 1f)
            val sg = beforeCropped.rgb[p + 1].coerceIn(0f, 1f)
            val sb = beforeCropped.rgb[p + 2].coerceIn(0f, 1f)

            val tr = afterCropped.rgb[p].coerceIn(0f, 1f)
            val tg = afterCropped.rgb[p + 1].coerceIn(0f, 1f)
            val tb = afterCropped.rgb[p + 2].coerceIn(0f, 1f)

            predictBaseline(sr, sg, sb, tmp)
            val errR = tr - tmp[0]
            val errG = tg - tmp[1]
            val errB = tb - tmp[2]

            val rf = sr * maxIdx
            val gf = sg * maxIdx
            val bf = sb * maxIdx
            val r0 = floor(rf).toInt().coerceIn(0, lutSize - 1)
            val g0 = floor(gf).toInt().coerceIn(0, lutSize - 1)
            val b0 = floor(bf).toInt().coerceIn(0, lutSize - 1)
            val r1 = min(r0 + 1, lutSize - 1)
            val g1 = min(g0 + 1, lutSize - 1)
            val b1 = min(b0 + 1, lutSize - 1)
            val dr = rf - r0
            val dg = gf - g0
            val db = bf - b0

            val wr0 = 1f - dr
            val wg0 = 1f - dg
            val wb0 = 1f - db

            splatCorner(resSum, resWeight, lutSize, r0, g0, b0, wr0 * wg0 * wb0, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r1, g0, b0, dr * wg0 * wb0, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r0, g1, b0, wr0 * dg * wb0, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r1, g1, b0, dr * dg * wb0, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r0, g0, b1, wr0 * wg0 * db, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r1, g0, b1, dr * wg0 * db, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r0, g1, b1, wr0 * dg * db, errR, errG, errB)
            splatCorner(resSum, resWeight, lutSize, r1, g1, b1, dr * dg * db, errR, errG, errB)
        }

        // Bayesian shrinkage toward 0 residual for sparse nodes
        val kPrior = 5.0f
        val observedDelta = FloatArray(nodeCount * 3)
        val fidelity = FloatArray(nodeCount)
        var coveredCells = 0
        for (idx in 0 until nodeCount) {
            val wt = resWeight[idx]
            if (wt > 0.05f) coveredCells++
            val shrink = wt / (wt + kPrior)
            val p3 = idx * 3
            if (wt > 1e-5f) {
                observedDelta[p3] = (resSum[p3] / wt) * shrink
                observedDelta[p3 + 1] = (resSum[p3 + 1] / wt) * shrink
                observedDelta[p3 + 2] = (resSum[p3 + 2] / wt) * shrink
            }
            fidelity[idx] = (wt / (wt + 8.0f)).coerceIn(0f, 0.92f)
        }

        // Step 6: 12 iterations of 3D Jacobi Laplacian diffusion on the residual field
        var curDelta = observedDelta.copyOf()
        var nextDelta = FloatArray(nodeCount * 3)
        val s2 = lutSize * lutSize

        repeat(12) {
            for (bi in 0 until lutSize) {
                for (gi in 0 until lutSize) {
                    for (ri in 0 until lutSize) {
                        val node = bi * s2 + gi * lutSize + ri
                        var sumR = 0f
                        var sumG = 0f
                        var sumB = 0f
                        var nCount = 0

                        if (ri > 0) { val ni = (node - 1) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }
                        if (ri < lutSize - 1) { val ni = (node + 1) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }
                        if (gi > 0) { val ni = (node - lutSize) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }
                        if (gi < lutSize - 1) { val ni = (node + lutSize) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }
                        if (bi > 0) { val ni = (node - s2) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }
                        if (bi < lutSize - 1) { val ni = (node + s2) * 3; sumR += curDelta[ni]; sumG += curDelta[ni + 1]; sumB += curDelta[ni + 2]; nCount++ }

                        val avgR = sumR / nCount
                        val avgG = sumG / nCount
                        val avgB = sumB / nCount
                        val alpha = fidelity[node]
                        val p3 = node * 3
                        nextDelta[p3] = alpha * observedDelta[p3] + (1f - alpha) * avgR
                        nextDelta[p3 + 1] = alpha * observedDelta[p3 + 1] + (1f - alpha) * avgG
                        nextDelta[p3 + 2] = alpha * observedDelta[p3 + 2] + (1f - alpha) * avgB
                    }
                }
            }
            val swap = curDelta
            curDelta = nextDelta
            nextDelta = swap
        }

        val finalData = FloatArray(nodeCount * 3)
        for (idx in finalData.indices) {
            finalData[idx] = (baseLut[idx] + curDelta[idx]).coerceIn(0f, 1f)
        }

        // Softly anchor unobserved extreme neutral corners to prevent extrapolation spikes
        if (resWeight[0] < 0.2f) {
            for (c in 0..2) {
                finalData[c] = ColorSpaces.lerp(finalData[c], 0f, 0.35f)
            }
        }
        val whiteNode = nodeCount - 1
        if (resWeight[whiteNode] < 0.2f) {
            val wBase = whiteNode * 3
            for (c in 0..2) {
                finalData[wBase + c] = ColorSpaces.lerp(finalData[wBase + c], 1f, 0.35f)
            }
        }
        // Enforce channel-wise monotonicity along the neutral gray diagonal (i, i, i)
        for (di in 1 until lutSize) {
            val prevBase = ((di - 1) * s2 + (di - 1) * lutSize + (di - 1)) * 3
            val curBase = (di * s2 + di * lutSize + di) * 3
            for (c in 0..2) {
                if (finalData[curBase + c] < finalData[prevBase + c]) {
                    finalData[curBase + c] = finalData[prevBase + c]
                }
            }
        }

        val cleanName = presetName.trim().ifEmpty { "Matched LUT" }
        val lut = Lut3D(lutSize, finalData, cleanName)

        // Step 7: Accuracy metrics (PSNR + Mean OKLab ΔE) + residual grain/vignette delta
        var mseSum = 0.0
        var deltaESum = 0.0
        val sampleOut = FloatArray(3)
        val labPred = FloatArray(3)
        val labTarg = FloatArray(3)
        val evalStride = max(1, n / 8000)
        var evalCount = 0

        var idxPx = 0
        while (idxPx < n) {
            val p = idxPx * 3
            lut.sampleTrilinear(
                beforeCropped.rgb[p],
                beforeCropped.rgb[p + 1],
                beforeCropped.rgb[p + 2],
                sampleOut
            )
            val dr = sampleOut[0] - afterCropped.rgb[p]
            val dg = sampleOut[1] - afterCropped.rgb[p + 1]
            val db = sampleOut[2] - afterCropped.rgb[p + 2]
            mseSum += (dr * dr + dg * dg + db * db) / 3.0

            ColorSpaces.srgbToOklab(sampleOut[0], sampleOut[1], sampleOut[2], labPred)
            ColorSpaces.srgbToOklab(afterCropped.rgb[p], afterCropped.rgb[p + 1], afterCropped.rgb[p + 2], labTarg)
            deltaESum += ColorSpaces.oklabDeltaE(labPred[0], labPred[1], labPred[2], labTarg[0], labTarg[1], labTarg[2])

            evalCount++
            idxPx += evalStride
        }

        val mse = max(mseSum / max(1, evalCount), 1e-7)
        val psnrDb = (10.0 * log10(1.0 / mse)).toFloat().coerceIn(0f, 60f)
        val meanDeltaE = (deltaESum / max(1, evalCount)).toFloat()
        val coveragePercent = (coveredCells * 100f / nodeCount).coerceIn(0f, 100f)

        // Residual grain & vignette difference between After and Before
        val vigBefore = MultiPhotoTasteExtractor.estimateVignette(beforeLuma, w, h)
        val vigAfter = MultiPhotoTasteExtractor.estimateVignette(afterLuma, w, h)
        val vignetteDelta = (vigAfter - vigBefore).coerceIn(0f, 0.7f)

        val grainBefore = MultiPhotoTasteExtractor.estimateGrain(beforeLuma, w, h)
        val grainAfter = MultiPhotoTasteExtractor.estimateGrain(afterLuma, w, h)
        val grainDelta = (grainAfter - grainBefore).coerceIn(0f, 0.65f)

        // Extract 5-swatch palette from the target edited photo for card UI
        val labSamples = ArrayList<Float>()
        val pStep = max(1, n / 480)
        var pi = 0
        while (pi < n) {
            val p = pi * 3
            ColorSpaces.srgbToOklab(afterCropped.rgb[p], afterCropped.rgb[p + 1], afterCropped.rgb[p + 2], labTarg)
            labSamples.add(labTarg[0])
            labSamples.add(labTarg[1])
            labSamples.add(labTarg[2])
            pi += pStep
        }
        val paletteHex = MultiPhotoTasteExtractor.extractOklabPalette(labSamples.toFloatArray(), k = 5)
        val id = "lut_${UUID.randomUUID().toString().take(8)}"

        val preset = CameraPreset(
            id = id,
            name = cleanName.uppercase(),
            subtitle = String.format("3D LUT %d³ · %.1f dB match", lutSize, psnrDb),
            source = PresetSource.BEFORE_AFTER_LUT,
            accentColorHex = 0xFFFF5420,
            paletteHex = paletteHex,
            grade = ColorGradeParams(
                grainAmount = grainDelta,
                grainSize = 1.0f,
                vignette = vignetteDelta,
                lutStrength = 1.0f
            ).normalized(),
            cameraSettings = BurnInCameraSettings(),
            customLutFileName = "$id.cube",
            createdAtEpochMs = System.currentTimeMillis(),
            tasteSummary = String.format("Exact %d³ LUT match · ΔE %.1f · %.0f%% gamut", lutSize, meanDeltaE, coveragePercent)
        )

        return BeforeAfterCalibrationResult(
            preset = preset,
            lut3DData = lut.data,
            lutSize = lut.size,
            psnrDb = psnrDb,
            meanDeltaE = meanDeltaE,
            coveragePercent = coveragePercent,
            alignmentCorrelation = corr,
            warningMessage = warning
        )
    }

    private fun splatCorner(
        resSum: FloatArray,
        resWeight: FloatArray,
        size: Int,
        ri: Int,
        gi: Int,
        bi: Int,
        w: Float,
        er: Float,
        eg: Float,
        eb: Float
    ) {
        if (w <= 1e-6f) return
        val idx = (bi * size + gi) * size + ri
        val p3 = idx * 3
        resSum[p3] += er * w
        resSum[p3 + 1] += eg * w
        resSum[p3 + 2] += eb * w
        resWeight[idx] += w
    }

    private fun applyAffine(w: FloatArray, r: Float, g: Float, b: Float): Float =
        (w[0] * r + w[1] * g + w[2] * b + w[3]).coerceIn(0f, 1f)

    /**
     * Ridge-regularized ordinary least squares for y = w0*r + w1*g + w2*b + w3.
     */
    private fun fitAffineChannel(
        srcR: FloatArray,
        srcG: FloatArray,
        srcB: FloatArray,
        dst: FloatArray,
        count: Int
    ): FloatArray {
        val xtx = Array(4) { DoubleArray(4) }
        val xty = DoubleArray(4)
        val x = DoubleArray(4)

        for (i in 0 until count) {
            x[0] = srcR[i].toDouble()
            x[1] = srcG[i].toDouble()
            x[2] = srcB[i].toDouble()
            x[3] = 1.0
            val y = dst[i].toDouble()
            for (r in 0 until 4) {
                xty[r] += x[r] * y
                for (c in 0 until 4) {
                    xtx[r][c] += x[r] * x[c]
                }
            }
        }

        // Mild ridge regularization scaled to sample count for numerical stability
        val lambda = max(0.5, count * 0.002)
        for (d in 0 until 3) {
            xtx[d][d] += lambda
        }
        xtx[3][3] += 1e-4

        val sol = solveLinear4x4(xtx, xty)
        return floatArrayOf(sol[0].toFloat(), sol[1].toFloat(), sol[2].toFloat(), sol[3].toFloat())
    }

    private fun solveLinear4x4(aIn: Array<DoubleArray>, bIn: DoubleArray): DoubleArray {
        val n = 4
        val a = Array(n) { r -> aIn[r].copyOf() }
        val b = bIn.copyOf()

        for (col in 0 until n) {
            var pivotRow = col
            var maxAbs = abs(a[col][col])
            for (r in col + 1 until n) {
                val cand = abs(a[r][col])
                if (cand > maxAbs) {
                    maxAbs = cand
                    pivotRow = r
                }
            }
            if (maxAbs < 1e-12) continue
            if (pivotRow != col) {
                val tmpRow = a[col]; a[col] = a[pivotRow]; a[pivotRow] = tmpRow
                val tmpB = b[col]; b[col] = b[pivotRow]; b[pivotRow] = tmpB
            }
            val pivot = a[col][col]
            for (r in col + 1 until n) {
                val factor = a[r][col] / pivot
                for (c in col until n) {
                    a[r][c] -= factor * a[col][c]
                }
                b[r] -= factor * b[col]
            }
        }

        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var sum = b[r]
            for (c in r + 1 until n) {
                sum -= a[r][c] * x[c]
            }
            x[r] = if (abs(a[r][r]) > 1e-12) sum / a[r][r] else 0.0
        }
        return x
    }

    private fun pearsonCorrelation(a: FloatArray, b: FloatArray): Float {
        val n = min(a.size, b.size)
        if (n < 2) return 0f
        var meanA = 0.0
        var meanB = 0.0
        for (i in 0 until n) {
            meanA += a[i]
            meanB += b[i]
        }
        meanA /= n
        meanB /= n
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in 0 until n) {
            val da = a[i] - meanA
            val db = b[i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        return if (denom < 1e-8) 0f else (num / denom).toFloat().coerceIn(-1f, 1f)
    }
}
