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
        assertEquals(1, sorted[0].queuePosition)
        assertEquals("feat/very-interesting-camera", sorted[1].branch)
        assertEquals(null, sorted[1].queuePosition)
        assertEquals("feat/old-no-manifest", sorted[2].branch)
        assertEquals(null, sorted[2].queuePosition)
    }

    @Test
    fun assignFifoQueue_preservesOrderEvenWhenOlderBranchIsIterated() {
        fun manifest(
            branch: String,
            code: Long,
            sha: String,
            createdUtc: String,
            builtUtc: String,
            state: String = "READY"
        ) = OtaReleaseManifest(
            versionCode = code,
            versionName = "1.2.0",
            channel = "debug",
            commitSha = sha,
            builtAtUtc = builtUtc,
            branch = branch,
            apkPath = "assets/debug/VeryInterestingCamera-debug.apk",
            apkUrl = "https://raw.githubusercontent.com/example/app.apk",
            sha256 = "0".repeat(64),
            sizeBytes = 1000L,
            releaseNotes = "note",
            queueCreatedAtUtc = createdUtc,
            queueState = state
        )

        // Branch A was created earlier (01:00), then iterated (builtAt 03:00, build 15).
        // Branch B was created later (02:00, build 12).
        val branchA = DebugBranchBuild(
            branch = "feat/dial-vibe",
            kind = BranchKind.FEAT,
            headSha = "aaa2222",
            manifest = manifest("feat/dial-vibe", 15, "aaa2222", "2026-12-26T01:00:00Z", "2026-12-26T03:00:00Z")
        )
        val branchB = DebugBranchBuild(
            branch = "feat/pro-iso",
            kind = BranchKind.FEAT,
            headSha = "bbb1111",
            manifest = manifest("feat/pro-iso", 12, "bbb1111", "2026-12-26T02:00:00Z", "2026-12-26T02:00:00Z")
        )

        val sorted = DebugBranchOtaManager.sortBranches(listOf(branchB, branchA))
        assertEquals("feat/dial-vibe", sorted[0].branch)
        assertEquals(1, sorted[0].queuePosition)
        assertEquals(null, sorted[0].blockedByBranch)
        assertEquals("feat/pro-iso", sorted[1].branch)
        assertEquals(2, sorted[1].queuePosition)
        assertEquals("feat/dial-vibe", sorted[1].blockedByBranch)

        // Cannot approve #2 even if running #2's exact commit
        assertTrue(!DebugBranchOtaManager.canApprove(sorted[1], "feat/pro-iso", "bbb1111"))
        // Cannot approve #1 if running an older commit SHA
        assertTrue(!DebugBranchOtaManager.canApprove(sorted[0], "feat/dial-vibe", "aaa1111"))
        // Can approve #1 when running exact HEAD SHA and not conflicted
        assertTrue(DebugBranchOtaManager.canApprove(sorted[0], "feat/dial-vibe", "aaa2222"))
        // Cannot approve #1 if conflicted
        val conflicted = sorted[0].copy(queueStatus = QueueStatus.CONFLICT)
        assertTrue(!DebugBranchOtaManager.canApprove(conflicted, "feat/dial-vibe", "aaa2222"))
    }

    @Test
    fun buildPromoteDispatchPayload_containsExpectedWorkflowInputs() {
        val json = DebugBranchOtaManager.buildPromoteDispatchPayload(
            action = PromoteAction.APPROVE,
            branch = "feat/dial-vibration-haptics",
            expectedHeadSha = "59e2228"
        )
        assertTrue(json.contains("\"ref\":\"${DebugBranchOtaManager.DEFAULT_BRANCH}\""))
        assertTrue(json.contains("\"action\":\"approve\""))
        assertTrue(json.contains("\"branch\":\"feat/dial-vibration-haptics\""))
        assertTrue(json.contains("\"expected_head_sha\":\"59e2228\""))
    }

    @Test
    fun parseHotManifestBuild_parsesSignedDexMetadataAndRejectsHttp() {
        val sha = "a".repeat(64)
        val url = DebugBranchOtaManager.buildRawHotManifestUrl("feat/dial-vibe", "1234abc")
        assertTrue(url.contains("feat%2Fdial-vibe/assets/hot/debug/latest.json?t=1234abc"))

        val validJson = """
            {
              "schemaVersion": 1,
              "channel": "debug",
              "branch": "feat/dial-vibe",
              "commitSha": "1234abc",
              "versionName": "1.3.0",
              "buildNumber": 21,
              "builtAtUtc": "2026-12-26T08:00:00Z",
              "minShellAbiVersion": 1,
              "dexPath": "assets/hot/debug/payload.dex",
              "dexUrl": "https://raw.githubusercontent.com/paramveer665/VeryInterestingCamera/feat%2Fdial-vibe/assets/hot/debug/payload.dex",
              "sha256": "$sha",
              "sizeBytes": 420000,
              "signature": "MEUCIQDx",
              "releaseNotes": "feat(hot): test",
              "queueCreatedAtUtc": "2026-12-26T07:00:00Z",
              "queueState": "READY"
            }
        """.trimIndent()
        val parsed = DebugBranchOtaManager.parseHotManifestBuild("feat/dial-vibe", "1234abc", validJson)
        assertTrue(parsed != null)
        assertTrue(parsed!!.isHotBundle)
        assertEquals(21L, parsed.hotBuildNumber)
        assertEquals(1, parsed.minShellAbiVersion)
        assertEquals(420000L, parsed.hotSizeBytes)
        assertEquals("READY", parsed.manifest?.queueState)

        val httpJson = validJson.replace("https://", "http://")
        assertEquals(null, DebugBranchOtaManager.parseHotManifestBuild("feat/dial-vibe", "1234abc", httpJson))
    }
}
