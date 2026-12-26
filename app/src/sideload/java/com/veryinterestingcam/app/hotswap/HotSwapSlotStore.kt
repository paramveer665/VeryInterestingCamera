package com.veryinterestingcam.app.hotswap

import java.io.File

data class HotSwapState(
    val activePayloadId: String? = null,
    val previousGoodPayloadId: String? = null,
    val stagedPayloadId: String? = null,
    val bootingPayloadId: String? = null,
    val quarantinedPayloadIds: Set<String> = emptySet(),
    val debugTrackedBranch: String? = null,
    val lastRollbackNotice: String? = null
)

data class StoredBundle(
    val payloadId: String,
    val manifest: HotPayloadManifest,
    val rawManifestJson: String,
    val dexBytes: ByteArray
)

data class BootPlan(
    val payloadIdToBoot: String?,
    val rollbackNotice: String? = null
)

/**
 * Pure-Kotlin atomic slot store for hot-swapped `.dex` bundles.
 * Tracks active, staged, previous-known-good, booting (crash-loop guard), and quarantined slots
 * under `<rootDir>/hot_swap/`.
 */
class HotSwapSlotStore(rootDir: File) {

    private val baseDir = File(rootDir, "hot_swap")
    private val bundlesDir = File(baseDir, "bundles")
    private val stateFile = File(baseDir, "state.json")

    @Synchronized
    fun readState(): HotSwapState {
        if (!stateFile.isFile) return HotSwapState()
        return try {
            val raw = stateFile.readText(Charsets.UTF_8)
            parseState(raw)
        } catch (_: Throwable) {
            HotSwapState()
        }
    }

    @Synchronized
    fun prepareBoot(): BootPlan {
        var state = readState()
        var notice: String? = state.lastRollbackNotice

        // Crash-loop guard: if the previous process died before markBootHealthy(), quarantine it.
        val crashedId = state.bootingPayloadId
        if (!crashedId.isNullOrBlank()) {
            val fallback = state.previousGoodPayloadId?.takeIf {
                it != crashedId && it !in state.quarantinedPayloadIds && hasBundleFiles(it)
            }
            notice = "Rolled back from crashing hot-swap bundle ($crashedId)"
            state = state.copy(
                activePayloadId = fallback,
                bootingPayloadId = null,
                stagedPayloadId = state.stagedPayloadId?.takeIf { it != crashedId },
                quarantinedPayloadIds = state.quarantinedPayloadIds + crashedId,
                lastRollbackNotice = notice
            )
            writeState(state)
            return BootPlan(payloadIdToBoot = fallback, rollbackNotice = notice)
        }

        // Promote a staged Release hot bundle cleanly on boot/resume.
        val stagedId = state.stagedPayloadId
        if (!stagedId.isNullOrBlank() && stagedId !in state.quarantinedPayloadIds && hasBundleFiles(stagedId)) {
            val prev = state.activePayloadId?.takeIf { it != stagedId && hasBundleFiles(it) }
                ?: state.previousGoodPayloadId
            state = state.copy(
                previousGoodPayloadId = prev,
                activePayloadId = stagedId,
                stagedPayloadId = null,
                bootingPayloadId = stagedId
            )
            writeState(state)
            pruneUnusedBundles(state)
            return BootPlan(payloadIdToBoot = stagedId, rollbackNotice = notice)
        }

        val activeId = state.activePayloadId?.takeIf {
            it !in state.quarantinedPayloadIds && hasBundleFiles(it)
        }
        if (activeId != null) {
            state = state.copy(bootingPayloadId = activeId)
            writeState(state)
        }
        return BootPlan(payloadIdToBoot = activeId, rollbackNotice = notice)
    }

    @Synchronized
    fun stageBundle(manifest: HotPayloadManifest, dexBytes: ByteArray, rawManifestJson: String): String {
        val id = manifest.payloadId()
        writeBundleFiles(id, dexBytes, rawManifestJson)
        val cur = readState()
        val next = cur.copy(
            stagedPayloadId = id,
            quarantinedPayloadIds = cur.quarantinedPayloadIds - id
        )
        writeState(next)
        pruneUnusedBundles(next)
        return id
    }

    @Synchronized
    fun activateBundleImmediately(
        manifest: HotPayloadManifest,
        dexBytes: ByteArray,
        rawManifestJson: String,
        trackDebugBranch: String? = null
    ): String {
        val id = manifest.payloadId()
        writeBundleFiles(id, dexBytes, rawManifestJson)
        val cur = readState()
        val prev = cur.activePayloadId?.takeIf { it != id && hasBundleFiles(it) }
            ?: cur.previousGoodPayloadId
        val next = cur.copy(
            previousGoodPayloadId = prev,
            activePayloadId = id,
            stagedPayloadId = if (cur.stagedPayloadId == id) null else cur.stagedPayloadId,
            bootingPayloadId = id,
            quarantinedPayloadIds = cur.quarantinedPayloadIds - id,
            debugTrackedBranch = trackDebugBranch ?: cur.debugTrackedBranch
        )
        writeState(next)
        pruneUnusedBundles(next)
        return id
    }

    @Synchronized
    fun promoteStagedNow(): String? {
        val cur = readState()
        val stagedId = cur.stagedPayloadId ?: return null
        if (stagedId in cur.quarantinedPayloadIds || !hasBundleFiles(stagedId)) return null
        val prev = cur.activePayloadId?.takeIf { it != stagedId && hasBundleFiles(it) }
            ?: cur.previousGoodPayloadId
        val next = cur.copy(
            previousGoodPayloadId = prev,
            activePayloadId = stagedId,
            stagedPayloadId = null,
            bootingPayloadId = stagedId
        )
        writeState(next)
        pruneUnusedBundles(next)
        return stagedId
    }

    @Synchronized
    fun markBootHealthy(payloadId: String?) {
        val cur = readState()
        if (cur.bootingPayloadId == null && cur.activePayloadId == payloadId) return
        val effectiveActive = payloadId?.takeIf { hasBundleFiles(it) } ?: cur.activePayloadId
        val next = cur.copy(
            activePayloadId = effectiveActive,
            bootingPayloadId = null
        )
        writeState(next)
    }

    @Synchronized
    fun quarantineAndRollback(failedId: String, reason: String): String? {
        val cur = readState()
        val quarantine = cur.quarantinedPayloadIds + failedId
        val fallback = cur.previousGoodPayloadId?.takeIf {
            it != failedId && it !in quarantine && hasBundleFiles(it)
        }
        val next = cur.copy(
            activePayloadId = fallback,
            stagedPayloadId = cur.stagedPayloadId?.takeIf { it != failedId },
            bootingPayloadId = null,
            quarantinedPayloadIds = quarantine,
            lastRollbackNotice = reason
        )
        writeState(next)
        return fallback
    }

    @Synchronized
    fun clearRollbackNotice() {
        val cur = readState()
        if (cur.lastRollbackNotice == null) return
        writeState(cur.copy(lastRollbackNotice = null))
    }

    @Synchronized
    fun resetToBuiltIn() {
        val cur = readState()
        val next = cur.copy(
            activePayloadId = null,
            previousGoodPayloadId = null,
            stagedPayloadId = null,
            bootingPayloadId = null,
            debugTrackedBranch = null,
            lastRollbackNotice = null
        )
        writeState(next)
    }

    @Synchronized
    fun setDebugTrackedBranch(branch: String?) {
        val cur = readState()
        writeState(cur.copy(debugTrackedBranch = branch?.takeIf { it.isNotBlank() }))
    }

    @Synchronized
    fun getDebugTrackedBranch(): String? = readState().debugTrackedBranch

    @Synchronized
    fun loadBundle(payloadId: String): StoredBundle? {
        val dir = File(bundlesDir, payloadId)
        val dexFile = File(dir, "payload.dex")
        val manFile = File(dir, "manifest.json")
        if (!dexFile.isFile || !manFile.isFile) return null
        return try {
            val rawJson = manFile.readText(Charsets.UTF_8)
            val manifest = HotBundleManifestParser.parse(rawJson)
            StoredBundle(
                payloadId = payloadId,
                manifest = manifest,
                rawManifestJson = rawJson,
                dexBytes = dexFile.readBytes()
            )
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    fun loadStagedManifest(): HotPayloadManifest? {
        val stagedId = readState().stagedPayloadId ?: return null
        val manFile = File(File(bundlesDir, stagedId), "manifest.json")
        if (!manFile.isFile) return null
        return try {
            HotBundleManifestParser.parse(manFile.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    private fun hasBundleFiles(payloadId: String): Boolean {
        val dir = File(bundlesDir, payloadId)
        return File(dir, "payload.dex").isFile && File(dir, "manifest.json").isFile
    }

    private fun writeBundleFiles(payloadId: String, dexBytes: ByteArray, rawManifestJson: String) {
        val dir = File(bundlesDir, payloadId).apply { mkdirs() }
        writeAtomic(File(dir, "payload.dex"), dexBytes)
        writeAtomic(File(dir, "manifest.json"), rawManifestJson.toByteArray(Charsets.UTF_8))
    }

    private fun writeAtomic(dest: File, bytes: ByteArray) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    private fun pruneUnusedBundles(state: HotSwapState) {
        val keep = setOfNotNull(
            state.activePayloadId,
            state.previousGoodPayloadId,
            state.stagedPayloadId,
            state.bootingPayloadId
        )
        bundlesDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name !in keep) {
                child.deleteRecursively()
            }
        }
    }

    private fun writeState(state: HotSwapState) {
        baseDir.mkdirs()
        val json = buildString {
            append('{')
            append("\"activePayloadId\":${nullableJsonString(state.activePayloadId)},")
            append("\"previousGoodPayloadId\":${nullableJsonString(state.previousGoodPayloadId)},")
            append("\"stagedPayloadId\":${nullableJsonString(state.stagedPayloadId)},")
            append("\"bootingPayloadId\":${nullableJsonString(state.bootingPayloadId)},")
            append("\"quarantinedPayloadIds\":[")
            state.quarantinedPayloadIds.sorted().forEachIndexed { idx, id ->
                if (idx > 0) append(',')
                append(jsonString(id))
            }
            append("],")
            append("\"debugTrackedBranch\":${nullableJsonString(state.debugTrackedBranch)},")
            append("\"lastRollbackNotice\":${nullableJsonString(state.lastRollbackNotice)}")
            append('}')
        }
        writeAtomic(stateFile, json.toByteArray(Charsets.UTF_8))
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseState(json: String): HotSwapState {
        val map = HotBundleManifestParser.Parser(json).parseValue() as? Map<String, Any?> ?: return HotSwapState()
        val qList = (map["quarantinedPayloadIds"] as? List<Any?>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        return HotSwapState(
            activePayloadId = (map["activePayloadId"] as? String)?.takeIf { it.isNotBlank() },
            previousGoodPayloadId = (map["previousGoodPayloadId"] as? String)?.takeIf { it.isNotBlank() },
            stagedPayloadId = (map["stagedPayloadId"] as? String)?.takeIf { it.isNotBlank() },
            bootingPayloadId = (map["bootingPayloadId"] as? String)?.takeIf { it.isNotBlank() },
            quarantinedPayloadIds = qList,
            debugTrackedBranch = (map["debugTrackedBranch"] as? String)?.takeIf { it.isNotBlank() },
            lastRollbackNotice = (map["lastRollbackNotice"] as? String)?.takeIf { it.isNotBlank() }
        )
    }

    private fun nullableJsonString(v: String?): String = if (v == null) "null" else jsonString(v)

    private fun jsonString(v: String): String = buildString {
        append('"')
        for (ch in v) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
        append('"')
    }
}
