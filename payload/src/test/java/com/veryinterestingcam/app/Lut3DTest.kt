package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.color.Lut3DGenerator
import com.veryinterestingcam.app.model.BuiltInPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Lut3DTest {

    @Test
    fun identityLutPreservesColorsTrilinearAndTetrahedral() {
        val lut = Lut3D.identity(17)
        val outTri = FloatArray(3)
        val outTet = FloatArray(3)
        val coords = floatArrayOf(0f, 0.13f, 0.37f, 0.5f, 0.79f, 1f)
        for (r in coords) {
            for (g in coords) {
                for (b in coords) {
                    lut.sampleTrilinear(r, g, b, outTri)
                    lut.sampleTetrahedral(r, g, b, outTet)
                    assertEquals(r, outTri[0], 1e-4f)
                    assertEquals(g, outTri[1], 1e-4f)
                    assertEquals(b, outTri[2], 1e-4f)
                    assertEquals(r, outTet[0], 1e-4f)
                    assertEquals(g, outTet[1], 1e-4f)
                    assertEquals(b, outTet[2], 1e-4f)
                }
            }
        }
    }

    @Test
    fun cubeExportAndParseRoundTripIsExact() {
        val portra = BuiltInPresets.byId("builtin_portra_400")!!
        val original = Lut3DGenerator.generateFromGrade(portra.grade, size = 9, title = "Portra Test")
        val cubeText = original.toCubeString()
        assertTrue(cubeText.contains("LUT_3D_SIZE 9"))
        assertTrue(cubeText.contains("TITLE \"Portra Test\""))

        val parsed = Lut3D.parseCube(cubeText)
        assertEquals(original.size, parsed.size)
        assertEquals("Portra Test", parsed.title)
        for (i in original.data.indices) {
            assertEquals(original.data[i], parsed.data[i], 1e-5f)
        }
    }

    @Test
    fun rgb8PackingHasExpectedLengthAndCorners() {
        val lut = Lut3D.identity(5)
        val bytes = lut.toRgb8ByteArray()
        assertEquals(5 * 5 * 5 * 3, bytes.size)
        // Origin (0,0,0) -> (0,0,0)
        assertEquals(0, bytes[0].toInt() and 0xFF)
        assertEquals(0, bytes[1].toInt() and 0xFF)
        assertEquals(0, bytes[2].toInt() and 0xFF)
        // Opposite corner (4,4,4) -> (255,255,255)
        val last = bytes.size - 3
        assertEquals(255, bytes[last].toInt() and 0xFF)
        assertEquals(255, bytes[last + 1].toInt() and 0xFF)
        assertEquals(255, bytes[last + 2].toInt() and 0xFF)
    }

    @Test
    fun parseCubeHandlesCommentsAndDomainRange() {
        val cube = """
            # Test comment
            TITLE "Mini"
            LUT_3D_SIZE 2
            DOMAIN_MIN 0.0 0.0 0.0
            DOMAIN_MAX 1.0 1.0 1.0
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        val parsed = Lut3D.parseCube(cube)
        assertEquals(2, parsed.size)
        assertEquals("Mini", parsed.title)
        val out = FloatArray(3)
        parsed.sampleTrilinear(1f, 0f, 0f, out)
        assertEquals(1f, out[0], 1e-5f)
        assertEquals(0f, out[1], 1e-5f)
        assertEquals(0f, out[2], 1e-5f)
    }
}
