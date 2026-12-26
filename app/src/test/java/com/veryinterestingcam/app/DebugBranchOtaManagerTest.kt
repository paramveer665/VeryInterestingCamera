package com.veryinterestingcam.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugBranchOtaManagerTest {

    @Test
    fun classifyBranch_categorizesPrefixesProperly() {
        assertEquals(BranchKind.BUG, DebugBranchOtaManager.classifyBranch("bug/camera-orientation-and-mirror"))
        assertEquals(BranchKind.FEAT, DebugBranchOtaManager.classifyBranch("feat/debug-branch-ota-and-version-page"))
        assertEquals(BranchKind.DEFAULT, DebugBranchOtaManager.classifyBranch(DebugBranchOtaManager.DEFAULT_BRANCH))
        assertEquals(BranchKind.DEFAULT, DebugBranchOtaManager.classifyBranch("main"))
        assertEquals(BranchKind.CICD, DebugBranchOtaManager.classifyBranch("cicd/live-sync"))
        assertEquals(BranchKind.OTHER, DebugBranchOtaManager.classifyBranch("experiment/lut-test"))
    }

    @Test
    fun buildRawManifestUrl_encodesSlashesAndCacheBusts() {
        val url = DebugBranchOtaManager.buildRawManifestUrl("bug/camera-orientation", "83c8939")
        assertTrue(url.contains("bug%2Fcamera-orientation/assets/debug/latest.json?t=83c8939"))
        assertTrue(url.startsWith("https://raw.githubusercontent.com/"))
    }

    @Test
    fun parseBranchesJson_extractsAllBranchesAndShortShas() {
        val sample = """
            [
              {
                "name": "bug/camera-orientation-and-mirror",
                "commit": { "sha": "83c8939f0908c7e16e3034080024fee8717e493b", "url": "https://api.github.com/..." },
                "protected": false
              },
              {
                "name": "feat/very-interesting-camera",
                "commit": { "sha": "7f4e1ad047244ce8aae2c32032f08172a0f83941", "url": "https://api.github.com/..." },
                "protected": false
              }
            ]
        """.trimIndent()

        val parsed = DebugBranchOtaManager.parseBranchesJson(sample)
        assertEquals(2, parsed.size)
        assertEquals("bug/camera-orientation-and-mirror", parsed[0].name)
        assertEquals("83c8939", parsed[0].headSha)
        assertEquals("feat/very-interesting-camera", parsed[1].name)
        assertEquals("7f4e1ad", parsed[1].headSha)
    }

    @Test
    fun sortBranches_putsPublishedHigherVersionCodesFirst() {
        fun fakeManifest(branch: String, code: Long, ver: String) = OtaReleaseManifest(
            versionCode = code,
            versionName = ver,
            channel = "debug",
            commitSha = "abc1234",
            builtAtUtc = "2026-12-26T02:00:00Z",
            branch = branch,
            apkPath = "assets/debug/VeryInterestingCamera-debug.apk",
            apkUrl = "https://raw.githubusercontent.com/example/app.apk",
            sha256 = "0".repeat(64),
            sizeBytes = 1000L,
            releaseNotes = "test"
        )

        val unsorted = listOf(
            DebugBranchBuild("feat/old-no-manifest", BranchKind.FEAT, "1111111", null),
            DebugBranchBuild("feat/very-interesting-camera", BranchKind.DEFAULT, "2222222", fakeManifest("feat/very-interesting-camera", 7, "1.0.0")),
            DebugBranchBuild("bug/fix-flip", BranchKind.BUG, "3333333", fakeManifest("bug/fix-flip", 9, "1.0.1"))
        )

        val sorted = DebugBranchOtaManager.sortBranches(unsorted)
        assertEquals("bug/fix-flip", sorted[0].branch)
        assertEquals("feat/very-interesting-camera", sorted[1].branch)
        assertEquals("feat/old-no-manifest", sorted[2].branch)
    }
}
