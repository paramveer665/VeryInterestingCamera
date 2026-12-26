package com.veryinterestingcam.app

import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.color.Lut3DGenerator
import com.veryinterestingcam.app.data.PresetJsonCodec
import com.veryinterestingcam.app.data.PresetRepository
import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.BuiltInPresets
import com.veryinterestingcam.app.model.BurnInCameraSettings
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.FrameStyle
import com.veryinterestingcam.app.model.HslBandAdjustment
import com.veryinterestingcam.app.model.PresetSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PresetJsonCodecAndRepoTest {

    @Test
    fun jsonCodecRoundTripsAllBuiltInPresets() {
        val builtins = BuiltInPresets.all()
        val json = PresetJsonCodec.encodePresetList(builtins)
        val decoded = PresetJsonCodec.decodePresetList(json)
        assertEquals(builtins.size, decoded.size)
        for (i in builtins.indices) {
            assertEquals(builtins[i].id, decoded[i].id)
            assertEquals(builtins[i].name, decoded[i].name)
            assertEquals(builtins[i].source, decoded[i].source)
            assertEquals(builtins[i].grade.contrast, decoded[i].grade.contrast, 1e-4f)
            assertEquals(builtins[i].grade.temperature, decoded[i].grade.temperature, 1e-4f)
            assertEquals(builtins[i].grade.hslBands.size, decoded[i].grade.hslBands.size)
            assertEquals(builtins[i].cameraSettings.aspectRatio, decoded[i].cameraSettings.aspectRatio)
            assertEquals(builtins[i].cameraSettings.frameStyle, decoded[i].cameraSettings.frameStyle)
            assertEquals(builtins[i].cameraSettings.burnDateStamp, decoded[i].cameraSettings.burnDateStamp)
        }
    }

    @Test
    fun repositorySavesLoadsDuplicatesAndDeletesCustomPresetsWithLut() {
        val tempDir = Files.createTempDirectory("vicam_repo_test").toFile()
        try {
            val repo = PresetRepository(tempDir)
            val baseCount = repo.loadAllPresets().size
            assertEquals(16, baseCount)
            assertEquals(baseCount, BuiltInPresets.all().map { it.id }.toSet().size)
            assertEquals(baseCount, BuiltInPresets.all().map { it.name.uppercase() }.toSet().size)

            val custom = CameraPreset(
                id = "test_01",
                name = "NIGHT \"NEON\"",
                subtitle = "Test custom look",
                source = PresetSource.BEFORE_AFTER_LUT,
                accentColorHex = 0xFFFF5420,
                paletteHex = listOf(0xFF111111, 0xFF333333, 0xFFFF5420),
                grade = ColorGradeParams(
                    fade = 0.08f,
                    halation = 0.35f,
                    hslBands = HslBandAdjustment.neutralList(),
                    lutStrength = 0.85f
                ),
                cameraSettings = BurnInCameraSettings(
                    aspectRatio = AspectRatioMode.RATIO_XPAN,
                    defaultEvBias = -0.3f,
                    frameStyle = FrameStyle.FILM_BORDER,
                    burnDateStamp = true
                )
            )
            val lut = Lut3DGenerator.generateFromGrade(ColorGradeParams(temperature = 0.25f), size = 9, title = "Neon")
            val saved = repo.saveCustomPreset(custom, lut)

            val reloadedRepo = PresetRepository(tempDir)
            val all = reloadedRepo.loadAllPresets()
            assertEquals(17, all.size)
            val loaded = all.firstOrNull { it.id == saved.id }
            assertNotNull(loaded)
            assertEquals("NIGHT \"NEON\"", loaded!!.name)
            assertEquals(AspectRatioMode.RATIO_XPAN, loaded.cameraSettings.aspectRatio)
            assertEquals(FrameStyle.FILM_BORDER, loaded.cameraSettings.frameStyle)
            assertTrue(loaded.cameraSettings.burnDateStamp)

            val loadedLut = reloadedRepo.loadLutForPreset(loaded)
            assertNotNull(loadedLut)
            assertEquals(9, loadedLut!!.size)

            val dup = reloadedRepo.duplicatePreset(loaded, "NEON COPY")
            assertEquals(18, reloadedRepo.loadAllPresets().size)
            assertNotNull(reloadedRepo.loadLutForPreset(dup))

            assertTrue(reloadedRepo.deleteCustomPreset(saved.id))
            assertNull(reloadedRepo.loadLutForPreset(loaded))
            assertEquals(17, reloadedRepo.loadAllPresets().size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun repositoryImportsExternalCubePreset() {
        val tempDir = Files.createTempDirectory("vicam_cube_import").toFile()
        try {
            val repo = PresetRepository(tempDir)
            val cubeText = Lut3D.identity(5, "Clean").toCubeString()
            val imported = repo.importCubePreset(cubeText, "MyCube")
            assertEquals(PresetSource.IMPORTED_CUBE, imported.source)
            assertNotNull(repo.loadLutForPreset(imported))
            assertEquals(5, repo.loadLutForPreset(imported)!!.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
