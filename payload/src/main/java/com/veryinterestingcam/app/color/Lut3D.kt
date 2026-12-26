package com.veryinterestingcam.app.color

import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 3D color Lookup Table (LUT) ordered with R fastest, then G, then B:
 * index = ((b * size + g) * size + r) * 3.
 * Matches both Adobe .cube specification and OpenGL ES 3.0 GL_TEXTURE_3D (width=R, height=G, depth=B).
 */
class Lut3D(
    val size: Int,
    val data: FloatArray,
    val title: String = "VeryInteresting Camera LUT"
) {
    init {
        require(size in 2..65) { "LUT size must be in 2..65, got $size" }
        val expected = size * size * size * 3
        require(data.size == expected) { "Expected $expected floats for ${size}^3 LUT, got ${data.size}" }
    }

    fun index(ri: Int, gi: Int, bi: Int): Int = ((bi * size + gi) * size + ri) * 3

    fun sampleTrilinear(r: Float, g: Float, b: Float, outRgb: FloatArray) {
        val maxIdx = (size - 1).toFloat()
        val rf = r.coerceIn(0f, 1f) * maxIdx
        val gf = g.coerceIn(0f, 1f) * maxIdx
        val bf = b.coerceIn(0f, 1f) * maxIdx

        val r0 = floor(rf).toInt().coerceIn(0, size - 1)
        val g0 = floor(gf).toInt().coerceIn(0, size - 1)
        val b0 = floor(bf).toInt().coerceIn(0, size - 1)
        val r1 = min(r0 + 1, size - 1)
        val g1 = min(g0 + 1, size - 1)
        val b1 = min(b0 + 1, size - 1)

        val dr = rf - r0
        val dg = gf - g0
        val db = bf - b0

        val i000 = index(r0, g0, b0)
        val i100 = index(r1, g0, b0)
        val i010 = index(r0, g1, b0)
        val i110 = index(r1, g1, b0)
        val i001 = index(r0, g0, b1)
        val i101 = index(r1, g0, b1)
        val i011 = index(r0, g1, b1)
        val i111 = index(r1, g1, b1)

        for (c in 0 until 3) {
            val c00 = data[i000 + c] + (data[i100 + c] - data[i000 + c]) * dr
            val c10 = data[i010 + c] + (data[i110 + c] - data[i010 + c]) * dr
            val c01 = data[i001 + c] + (data[i101 + c] - data[i001 + c]) * dr
            val c11 = data[i011 + c] + (data[i111 + c] - data[i011 + c]) * dr

            val c0 = c00 + (c10 - c00) * dg
            val c1 = c01 + (c11 - c01) * dg
            outRgb[c] = (c0 + (c1 - c0) * db).coerceIn(0f, 1f)
        }
    }

    /**
     * Higher-precision tetrahedral interpolation preserving smooth skin & diagonal grays.
     */
    fun sampleTetrahedral(r: Float, g: Float, b: Float, outRgb: FloatArray) {
        val maxIdx = (size - 1).toFloat()
        val rf = r.coerceIn(0f, 1f) * maxIdx
        val gf = g.coerceIn(0f, 1f) * maxIdx
        val bf = b.coerceIn(0f, 1f) * maxIdx

        val r0 = floor(rf).toInt().coerceIn(0, size - 1)
        val g0 = floor(gf).toInt().coerceIn(0, size - 1)
        val b0 = floor(bf).toInt().coerceIn(0, size - 1)
        val r1 = min(r0 + 1, size - 1)
        val g1 = min(g0 + 1, size - 1)
        val b1 = min(b0 + 1, size - 1)

        val dr = rf - r0
        val dg = gf - g0
        val db = bf - b0

        val c000 = index(r0, g0, b0)
        val c111 = index(r1, g1, b1)

        for (c in 0 until 3) {
            val v000 = data[c000 + c]
            val v111 = data[c111 + c]
            val result = if (dr >= dg) {
                if (dg >= db) {
                    val v100 = data[index(r1, g0, b0) + c]
                    val v110 = data[index(r1, g1, b0) + c]
                    v000 + dr * (v100 - v000) + dg * (v110 - v100) + db * (v111 - v110)
                } else if (dr >= db) {
                    val v100 = data[index(r1, g0, b0) + c]
                    val v101 = data[index(r1, g0, b1) + c]
                    v000 + dr * (v100 - v000) + db * (v101 - v100) + dg * (v111 - v101)
                } else {
                    val v001 = data[index(r0, g0, b1) + c]
                    val v101 = data[index(r1, g0, b1) + c]
                    v000 + db * (v001 - v000) + dr * (v101 - v001) + dg * (v111 - v101)
                }
            } else {
                if (db >= dg) {
                    val v001 = data[index(r0, g0, b1) + c]
                    val v011 = data[index(r0, g1, b1) + c]
                    v000 + db * (v001 - v000) + dg * (v011 - v001) + dr * (v111 - v011)
                } else if (db >= dr) {
                    val v010 = data[index(r0, g1, b0) + c]
                    val v011 = data[index(r0, g1, b1) + c]
                    v000 + dg * (v010 - v000) + db * (v011 - v010) + dr * (v111 - v011)
                } else {
                    val v010 = data[index(r0, g1, b0) + c]
                    val v110 = data[index(r1, g1, b0) + c]
                    v000 + dg * (v010 - v000) + dr * (v110 - v010) + db * (v111 - v110)
                }
            }
            outRgb[c] = result.coerceIn(0f, 1f)
        }
    }

    /**
     * Serializes to Adobe .cube format.
     */
    fun toCubeString(): String {
        val sb = StringBuilder(size * size * size * 28 + 128)
        val cleanTitle = title.replace('"', '\'').replace('\n', ' ').trim()
        sb.append("TITLE \"").append(cleanTitle).append("\"\n")
        sb.append("LUT_3D_SIZE ").append(size).append('\n')
        sb.append("DOMAIN_MIN 0.0 0.0 0.0\n")
        sb.append("DOMAIN_MAX 1.0 1.0 1.0\n\n")
        for (i in data.indices step 3) {
            sb.append(
                String.format(
                    Locale.US,
                    "%.6f %.6f %.6f\n",
                    data[i].coerceIn(0f, 1f),
                    data[i + 1].coerceIn(0f, 1f),
                    data[i + 2].coerceIn(0f, 1f)
                )
            )
        }
        return sb.toString()
    }

    /**
     * Tightly packed unsigned RGB8 byte buffer ready for GLES30.glTexImage3D
     * with GL_UNPACK_ALIGNMENT = 1.
     */
    fun toRgb8ByteArray(): ByteArray {
        val bytes = ByteArray(data.size)
        for (i in data.indices) {
            bytes[i] = (data[i].coerceIn(0f, 1f) * 255f).roundToInt().toByte()
        }
        return bytes
    }

    companion object {
        fun identity(size: Int = 17, title: String = "Identity"): Lut3D {
            val data = FloatArray(size * size * size * 3)
            val denom = max(1, size - 1).toFloat()
            var ptr = 0
            for (b in 0 until size) {
                for (g in 0 until size) {
                    for (r in 0 until size) {
                        data[ptr++] = r / denom
                        data[ptr++] = g / denom
                        data[ptr++] = b / denom
                    }
                }
            }
            return Lut3D(size, data, title)
        }

        /**
         * Parses an Adobe .cube 3D LUT file.
         */
        fun parseCube(text: String): Lut3D {
            var lutSize = -1
            var title = "Imported LUT"
            val domainMin = floatArrayOf(0f, 0f, 0f)
            val domainMax = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>()

            for (rawLine in text.lineSequence()) {
                val line = rawLine.substringBefore('#').trim()
                if (line.isEmpty()) continue
                val upper = line.uppercase(Locale.US)
                when {
                    upper.startsWith("TITLE") -> {
                        val after = line.substring(5).trim()
                        title = after.trim('"').ifEmpty { title }
                    }
                    upper.startsWith("LUT_3D_SIZE") -> {
                        val token = line.split(Regex("\\s+")).getOrNull(1)
                            ?: throw IllegalArgumentException("Invalid LUT_3D_SIZE line: $line")
                        lutSize = token.toIntOrNull()
                            ?: throw IllegalArgumentException("Non-integer LUT_3D_SIZE: $token")
                    }
                    upper.startsWith("DOMAIN_MIN") -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMin[0] = parts[1].toFloat()
                            domainMin[1] = parts[2].toFloat()
                            domainMin[2] = parts[3].toFloat()
                        }
                    }
                    upper.startsWith("DOMAIN_MAX") -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMax[0] = parts[1].toFloat()
                            domainMax[1] = parts[2].toFloat()
                            domainMax[2] = parts[3].toFloat()
                        }
                    }
                    upper.startsWith("LUT_1D_SIZE") || upper.startsWith("LUT_3D_INPUT_RANGE") -> {
                        // Ignore unsupported metadata lines gracefully
                    }
                    else -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val rv = parts[0].toFloatOrNull()
                            val gv = parts[1].toFloatOrNull()
                            val bv = parts[2].toFloatOrNull()
                            if (rv != null && gv != null && bv != null) {
                                val spanR = max(domainMax[0] - domainMin[0], 1e-5f)
                                val spanG = max(domainMax[1] - domainMin[1], 1e-5f)
                                val spanB = max(domainMax[2] - domainMin[2], 1e-5f)
                                values.add(((rv - domainMin[0]) / spanR).coerceIn(0f, 1f))
                                values.add(((gv - domainMin[1]) / spanG).coerceIn(0f, 1f))
                                values.add(((bv - domainMin[2]) / spanB).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }

            if (lutSize !in 2..65) {
                throw IllegalArgumentException("Missing or unsupported LUT_3D_SIZE: $lutSize")
            }
            val expected = lutSize * lutSize * lutSize * 3
            if (values.size != expected) {
                throw IllegalArgumentException(
                    "Expected $expected color entries for ${lutSize}^3 LUT, found ${values.size}"
                )
            }
            val arr = FloatArray(expected) { idx -> values[idx] }
            return Lut3D(lutSize, arr, title)
        }
    }
}
