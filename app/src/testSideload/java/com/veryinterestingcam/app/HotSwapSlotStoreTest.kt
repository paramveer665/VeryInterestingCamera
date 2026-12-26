package com.veryinterestingcam.app.hotswap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class HotSwapSlotStoreTest {

    private fun manifest(channel: String, branch: String, build: Long, sha: String): HotPayloadManifest {
        return HotPayloadManifest(
            channel = channel,
            branch = branch,
            commitSha = sha,
            versionName = "1.3.0",
            buildNumber = build,
            dexUrl = "https://example.com/$sha.dex",
            sha256 = "a".repeat(64),
            sizeBytes = 5L,
            signature = "SIG=="
        )
    }

    @Test
    fun stagePromoteBootAndCrashLoopRollback_workAtomically() {
        val root = Files.createTempDirectory("vicam_hotswap_store").toFile()
        try {
            val store = HotSwapSlotStore(root)

            // 1. Stage v1, boot it, mark healthy
            val m1 = manifest("release", "feat/very-interesting-camera", 10L, "aaa1111")
            val id1 = store.stageBundle(m1, "dex11".toByteArray(), """{"channel":"release","branch":"feat/very-interesting-camera","commitSha":"aaa1111","versionName":"1.3.0","buildNumber":10,"dexUrl":"https://example.com/1.dex","sha256":"${"a".repeat(64)}","sizeBytes":5,"signature":"S"}""")
            val boot1 = store.prepareBoot()
            assertEquals(id1, boot1.payloadIdToBoot)
            assertEquals(id1, store.readState().bootingPayloadId)
            store.markBootHealthy(id1)
            assertNull(store.readState().bootingPayloadId)
            assertEquals(id1, store.readState().activePayloadId)

            // 2. Stage v2, boot it, simulate crash BEFORE markBootHealthy()
            val m2 = manifest("release", "feat/very-interesting-camera", 11L, "bbb2222")
            val id2 = store.stageBundle(m2, "dex22".toByteArray(), """{"channel":"release","branch":"feat/very-interesting-camera","commitSha":"bbb2222","versionName":"1.3.0","buildNumber":11,"dexUrl":"https://example.com/2.dex","sha256":"${"a".repeat(64)}","sizeBytes":5,"signature":"S"}""")
            val boot2 = store.prepareBoot()
            assertEquals(id2, boot2.payloadIdToBoot)
            assertEquals(id1, store.readState().previousGoodPayloadId)

            // Process died -> next prepareBoot() detects bootingPayloadId=id2 and rolls back to id1!
            val recovery = store.prepareBoot()
            assertEquals(id1, recovery.payloadIdToBoot)
            assertNotNull(recovery.rollbackNotice)
            assertTrue(id2 in store.readState().quarantinedPayloadIds)
            store.markBootHealthy(id1)

            // 3. Simulate crash on id1 itself -> falls back cleanly to null (builtin-payload.dex)
            store.prepareBoot()
            val builtinRecovery = store.prepareBoot()
            assertNull(builtinRecovery.payloadIdToBoot)
            assertTrue(id1 in store.readState().quarantinedPayloadIds)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun debugBranchTrackingAndOlderCommitRollback_succeed() {
        val root = Files.createTempDirectory("vicam_debug_hotswap").toFile()
        try {
            val store = HotSwapSlotStore(root)
            val mNew = manifest("debug", "feat/a", 20L, "new2222")
            val mOld = manifest("debug", "feat/b", 12L, "old1111")
            val jsonNew = """{"channel":"debug","branch":"feat/a","commitSha":"new2222","versionName":"1.3.0","buildNumber":20,"dexUrl":"https://example.com/n.dex","sha256":"${"a".repeat(64)}","sizeBytes":5,"signature":"S"}"""
            val jsonOld = """{"channel":"debug","branch":"feat/b","commitSha":"old1111","versionName":"1.3.0","buildNumber":12,"dexUrl":"https://example.com/o.dex","sha256":"${"a".repeat(64)}","sizeBytes":5,"signature":"S"}"""

            val idNew = store.activateBundleImmediately(mNew, "newdx".toByteArray(), jsonNew, trackDebugBranch = "feat/a")
            assertEquals("feat/a", store.getDebugTrackedBranch())
            store.markBootHealthy(idNew)

            // Rollback directly to an older build number on another branch
            val idOld = store.activateBundleImmediately(mOld, "olddx".toByteArray(), jsonOld, trackDebugBranch = "feat/b")
            assertEquals(idOld, store.readState().activePayloadId)
            assertEquals(idNew, store.readState().previousGoodPayloadId)
            assertEquals("feat/b", store.getDebugTrackedBranch())

            store.resetToBuiltIn()
            assertNull(store.readState().activePayloadId)
            assertNull(store.getDebugTrackedBranch())
        } finally {
            root.deleteRecursively()
        }
    }
}
