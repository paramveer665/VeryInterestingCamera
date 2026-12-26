package com.veryinterestingcam.app.hotswap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HotBundleManifestTest {

    @Test
    fun parseAndCanonicalize_roundTripsFieldsSafely() {
        val sha = "0123456789abcdef".repeat(4)
        val json = """
            {
              "schemaVersion": 1,
              "channel": "release",
              "branch": "feat/very-interesting-camera",
              "commitSha": "9f8e7d6",
              "versionName": "1.3.0",
              "buildNumber": 18,
              "builtAtUtc": "2026-12-26T08:00:00Z",
              "minShellAbiVersion": 1,
              "dexPath": "assets/hot/release/payload.dex",
              "dexUrl": "https://raw.githubusercontent.com/paramveer665/VeryInterestingCamera/feat/very-interesting-camera/assets/hot/release/payload.dex",
              "sha256": "${sha.uppercase()}",
              "sizeBytes": 512000,
              "signature": "MEUCIQAbc=",
              "releaseNotes": "feat(ota): \"pure\" hot-swap\nready"
            }
        """.trimIndent()

        val manifest = HotBundleManifestParser.parse(json)
        assertEquals("release", manifest.channel)
        assertEquals("9f8e7d6", manifest.commitSha)
        assertEquals(18L, manifest.buildNumber)
        assertEquals(sha, manifest.sha256)
        assertEquals(512000L, manifest.sizeBytes)
        assertTrue(manifest.releaseNotes.contains("\"pure\""))

        val canonical = HotBundleManifestParser.canonicalSigningPayload(manifest)
        assertEquals(
            "vicam-hot-v1|channel=release|branch=feat/very-interesting-camera|commit=9f8e7d6|version=1.3.0|build=18|minShellAbi=1|size=512000|sha256=$sha",
            canonical
        )
        assertTrue(manifest.payloadId().startsWith("release_feat_very-interesting-camera_b18_9f8e7d6"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMissingSignature() {
        val sha = "a".repeat(64)
        HotBundleManifestParser.parse(
            """{"channel":"debug","branch":"feat/a","commitSha":"1111111","versionName":"1.3.0","buildNumber":1,"dexUrl":"https://x/y","sha256":"$sha","sizeBytes":10}"""
        )
    }
}
