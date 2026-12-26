package com.veryinterestingcam.app

import com.veryinterestingcam.app.data.PresetJsonCodec
import com.veryinterestingcam.app.data.PresetRepository
import com.veryinterestingcam.app.model.BuiltInPresets
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.update.LiveConfigSyncManager
import com.veryinterestingcam.app.update.OtaManifestParser
import com.veryinterestingcam.app.update.OtaUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LiveConfigSyncManagerTest {

    @Test
    fun parseConfig_clampsTuningAndReadsFlagsAndShaderOverride() {
        val json = """
            {
              "configVersion": 7,
              "minNativeVersionCode": 5,
              "updatedAtUtc": "2026-12-26T00:00:00Z",
              "commitSha": "abc1234",
              "note": "Dial tuning bump",
              "tuning": {
                "dialPxPerDetent": 120.0,
                "meterIntervalMs": 20,
                "highlightProtectBiasEv": 2.5,
                "defaultJpegQuality": 50
              },
              "featureFlags": {
                "hapticsEnabled": false,
                "defaultHighlightProtect": true,
                "defaultHistogramEnabled": true,
                "defaultZebraEnabled": false,
                "showMinorOtaBadge": false
              },
              "remotePresets": [],
              "shaders": {
                "gradeFunctionsGlsl": "vec3 applyTone(vec3 c){ return c; }"
              }
            }
        """.trimIndent()

        val bundle = LiveConfigSyncManager.parse(json)
        assertEquals(7, bundle.configVersion)
        assertEquals(5L, bundle.minNativeVersionCode)
        assertEquals("abc1234", bundle.commitSha)
        assertEquals("Dial tuning bump", bundle.note)

        // Clamped ranges
        assertEquals(64f, bundle.tuning.dialPxPerDetent, 1e-4f)
        assertEquals(80L, bundle.tuning.meterIntervalMs)
        assertEquals(1.2f, bundle.tuning.highlightProtectBiasEv, 1e-4f)
        assertEquals(80, bundle.tuning.defaultJpegQuality)

        // Flags
        assertFalse(bundle.featureFlags.hapticsEnabled)
        assertTrue(bundle.featureFlags.defaultHighlightProtect)
        assertTrue(bundle.featureFlags.defaultHistogramEnabled)
        assertFalse(bundle.featureFlags.defaultZebraEnabled)
        assertFalse(bundle.featureFlags.showMinorOtaBadge)

        assertTrue(bundle.remotePresets.isEmpty())
        assertEquals("vec3 applyTone(vec3 c){ return c; }", bundle.gradeFunctionsGlslOverride)
    }

    @Test
    fun parseConfig_decodesRemotePresetsAndHandlesNullShader() {
        val sample = BuiltInPresets.all().first().copy(
            id = "remote_night_glow",
            name = "NIGHT GLOW",
            source = PresetSource.CUSTOM
        )
        val encoded = PresetJsonCodec.encodePresetList(listOf(sample))
        // Extract inner array from {"schemaVersion":1,"presets":[...]}
        val start = encoded.indexOf('[')
        val end = encoded.lastIndexOf(']') + 1
        val presetsArrayJson = encoded.substring(start, end)

        val json = """
            {
              "configVersion": 2,
              "minNativeVersionCode": 1,
              "tuning": {},
              "featureFlags": {},
              "remotePresets": $presetsArrayJson,
              "shaders": {
                "gradeFunctionsGlsl": null
              }
            }
        """.trimIndent()

        val bundle = LiveConfigSyncManager.parse(json)
        assertEquals(2, bundle.configVersion)
        assertEquals(1, bundle.remotePresets.size)
        assertEquals("remote_night_glow", bundle.remotePresets.first().id)
        assertEquals("NIGHT GLOW", bundle.remotePresets.first().name)
        assertNull(bundle.gradeFunctionsGlslOverride)
    }

    @Test
    fun repositoryLoadAllPresets_mergesRemoteAndPreservesCustom() {
        val tmpDir = File.createTempFile("vicam_live_repo", "").apply {
            delete()
            mkdirs()
        }
        try {
            val repo = PresetRepository(tmpDir)
            val custom = BuiltInPresets.all().first().copy(
                id = "custom_user_1",
                name = "MY CUSTOM",
                source = PresetSource.CUSTOM
            )
            repo.saveCustomPreset(custom, null)

            val builtInOverride = BuiltInPresets.all().first().copy(
                id = BuiltInPresets.all().first().id,
                name = "SUPER LIVE"
            )
            val newRemote = BuiltInPresets.all().last().copy(
                id = "remote_cinema_99",
                name = "CINEMA 99"
            )

            val merged = repo.loadAllPresets(listOf(builtInOverride, newRemote))
            assertTrue(merged.any { it.id == "custom_user_1" && it.name == "MY CUSTOM" })
            assertTrue(merged.any { it.id == builtInOverride.id && it.name == "SUPER LIVE" })
            assertTrue(merged.any { it.id == "remote_cinema_99" && it.name == "CINEMA 99" })
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun isMajorUpdate_quietForMinorBuildsAndTrueForMajorOrMinNativeBump() {
        val minorJson = """
            {
              "versionCode": 6,
              "versionName": "1.0.0",
              "channel": "ci",
              "commitSha": "1111111",
              "builtAtUtc": "2026-12-26T00:00:00Z",
              "branch": "feat/very-interesting-camera",
              "apkPath": "assets/releases/v1.0.0/VeryInterestingCamera-v1.0.0-release.apk",
              "apkUrl": "https://example.com/app.apk",
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "sizeBytes": 12345,
              "releaseNotes": "Minor tweak",
              "majorNativeUpdate": false,
              "minNativeVersionCode": 1
            }
        """.trimIndent()
        val minor = OtaManifestParser.parse(minorJson)
        assertFalse(OtaUpdateManager.isMajorUpdate(installedVersionCode = 5L, manifest = minor))

        val majorFlag = minor.copy(majorNativeUpdate = true)
        assertTrue(OtaUpdateManager.isMajorUpdate(installedVersionCode = 5L, manifest = majorFlag))

        val minNativeBump = minor.copy(majorNativeUpdate = false, minNativeVersionCode = 6L)
        assertTrue(OtaUpdateManager.isMajorUpdate(installedVersionCode = 5L, manifest = minNativeBump))
    }

    @Test
    fun shaderSourcesOverride_replacesValidBlockAndFallsBackOnInvalid() {
        val builtInCam = com.veryinterestingcam.app.gl.ShaderSources.CAMERA_FRAGMENT_SHADER
        val builtInStill = com.veryinterestingcam.app.gl.ShaderSources.STILL_FRAGMENT_SHADER
        assertEquals(builtInCam, com.veryinterestingcam.app.gl.ShaderSources.buildCameraFragmentShader(null))
        assertEquals(builtInCam, com.veryinterestingcam.app.gl.ShaderSources.buildCameraFragmentShader("bad glsl"))
        assertEquals(builtInStill, com.veryinterestingcam.app.gl.ShaderSources.buildStillFragmentShader(""))

        val custom = """
            precision highp float;
            vec3 srgbToLinear(vec3 c) { return c; }
            vec3 applyFullGrade(vec3 src, vec3 blur, vec3 psf, vec2 uv) { return src; }
        """.trimIndent()
        assertTrue(com.veryinterestingcam.app.gl.ShaderSources.isValidGradeFunctionsOverride(custom))
        val patchedCam = com.veryinterestingcam.app.gl.ShaderSources.buildCameraFragmentShader(custom)
        val patchedStill = com.veryinterestingcam.app.gl.ShaderSources.buildStillFragmentShader(custom)
        assertTrue(patchedCam.contains("return src;"))
        assertTrue(patchedStill.contains("return src;"))
        assertTrue(patchedCam.contains("uZebraEnabled"))
        assertFalse(patchedStill.contains("uZebraEnabled"))
    }
}
