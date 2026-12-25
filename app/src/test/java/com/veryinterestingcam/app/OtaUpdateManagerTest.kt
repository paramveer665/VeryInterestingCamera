package com.veryinterestingcam.app

import com.veryinterestingcam.app.update.OtaManifestParser
import com.veryinterestingcam.app.update.OtaUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OtaUpdateManagerTest {

    @Test
    fun parsesOtaManifestWithEscapedNotesAndFields() {
        val sha = "a".repeat(64)
        val json = """
            {
              "versionCode": 42,
              "versionName": "1.2.0",
              "channel": "ci",
              "commitSha": "abc1234",
              "builtAtUtc": "2026-12-25T20:00:00Z",
              "branch": "feat/very-interesting-camera",
              "apkPath": "assets/releases/v1.2.0/VeryInterestingCamera-v1.2.0-release.apk",
              "apkUrl": "https://raw.githubusercontent.com/paramveer665/VeryInterestingCamera/feat/very-interesting-camera/assets/releases/v1.2.0/VeryInterestingCamera-v1.2.0-release.apk",
              "sha256": "$sha",
              "sizeBytes": 11599431,
              "releaseNotes": "feat(ota): \"zero-touch\" updates\\nready"
            }
        """.trimIndent()

        val manifest = OtaManifestParser.parse(json)
        assertEquals(42L, manifest.versionCode)
        assertEquals("1.2.0", manifest.versionName)
        assertEquals("ci", manifest.channel)
        assertEquals("abc1234", manifest.commitSha)
        assertEquals(11599431L, manifest.sizeBytes)
        assertEquals(sha, manifest.sha256)
        assertEquals("assets/releases/v1.2.0/VeryInterestingCamera-v1.2.0-release.apk", manifest.apkPath)
        assertTrue(manifest.releaseNotes.contains("\"zero-touch\""))
    }

    @Test
    fun isUpdateAvailableEnforcesNewerVersionHttpsAndValidSha256() {
        val sha = "0123456789abcdef".repeat(4)
        val base = OtaManifestParser.parse(
            """
            {
              "versionCode": 5,
              "versionName": "1.0.0",
              "apkUrl": "https://raw.githubusercontent.com/paramveer665/VeryInterestingCamera/HEAD/assets/releases/v1.0.0/app.apk",
              "sha256": "$sha"
            }
            """.trimIndent()
        )
        assertTrue(OtaUpdateManager.isUpdateAvailable(4L, base))
        assertFalse(OtaUpdateManager.isUpdateAvailable(5L, base))
        assertFalse(OtaUpdateManager.isUpdateAvailable(6L, base))
        assertFalse(OtaUpdateManager.isUpdateAvailable(1L, base.copy(apkUrl = "http://example.com/app.apk")))
        assertFalse(OtaUpdateManager.isUpdateAvailable(1L, base.copy(sha256 = "short")))
    }

    @Test
    fun verifySha256MatchesExactBytesAndRejectsTampering() {
        val tmp = Files.createTempFile("vicam_ota_test", ".apk").toFile()
        try {
            tmp.writeBytes("VeryInterestingCamera-OTA-payload".toByteArray(Charsets.UTF_8))
            val expected = OtaUpdateManager.computeSha256Hex(tmp)
            assertEquals(64, expected.length)
            assertTrue(OtaUpdateManager.verifySha256(tmp, expected))
            assertTrue(OtaUpdateManager.verifySha256(tmp, expected.uppercase()))

            tmp.writeBytes("VeryInterestingCamera-OTA-tampered".toByteArray(Charsets.UTF_8))
            assertFalse(OtaUpdateManager.verifySha256(tmp, expected))
        } finally {
            tmp.delete()
        }
    }
}
