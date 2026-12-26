package com.veryinterestingcam.app.update

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class BranchKind(val label: String) {
    BUG("BUG"),
    FEAT("FEAT"),
    CICD("CICD"),
    DEFAULT("DEFAULT"),
    OTHER("BRANCH")
}

enum class QueueStatus(val label: String) {
    READY("READY"),
    NEEDS_REBASE("NEEDS REBASE"),
    CONFLICT("CONFLICT"),
    DEFAULT("DEFAULT"),
    NON_QUEUE("INFO"),
    UNBUILT("NO BUILD")
}

enum class PromoteAction(val value: String) {
    APPROVE("approve"),
    REJECT("reject")
}

data class GitHubBranchRef(
    val name: String,
    val headSha: String
)

data class DebugBranchBuild(
    val branch: String,
    val kind: BranchKind,
    val headSha: String,
    val manifest: OtaReleaseManifest?,
    val queuePosition: Int? = null,
    val blockedByBranch: String? = null,
    val queueStatus: QueueStatus = QueueStatus.UNBUILT,
    val hotManifestJson: String? = null,
    val hotBuildNumber: Long? = null,
    val minShellAbiVersion: Int = 1,
    val hotSizeBytes: Long = 0L,
    val hotCommitSha: String = "",
    val isHotBundle: Boolean = false
)

/**
 * Pure-Kotlin discovery & FIFO promotion manager for branch-aware Debug OTA updates.
 * Queries GitHub's Branches API (1 call) and fetches each branch's
 * `assets/hot/debug/latest.json` (falling back to legacy `assets/debug/latest.json`)
 * directly from raw.githubusercontent.com.
 */
object DebugBranchOtaManager {

    const val DEFAULT_BRANCH = "feat/very-interesting-camera"
    const val PROMOTE_WORKFLOW_FILE = "promote-branch.yml"
    const val BRANCHES_API_URL =
        "https://api.github.com/repos/${OtaUpdateManager.REPO_SLUG}/branches?per_page=100"
    const val PROMOTE_DISPATCH_API_URL =
        "https://api.github.com/repos/${OtaUpdateManager.REPO_SLUG}/actions/workflows/$PROMOTE_WORKFLOW_FILE/dispatches"
    const val DEBUG_MANIFEST_PATH = "assets/debug/latest.json"
    const val DEBUG_HOT_MANIFEST_PATH = "assets/hot/debug/latest.json"

    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 9000
    private const val USER_AGENT = "VeryInterestingCamera-DebugOTA"

    fun classifyBranch(branchName: String): BranchKind = when {
        branchName == DEFAULT_BRANCH || branchName == "main" -> BranchKind.DEFAULT
        branchName.startsWith("bug/") -> BranchKind.BUG
        branchName.startsWith("feat/") -> BranchKind.FEAT
        branchName.startsWith("cicd/") -> BranchKind.CICD
        else -> BranchKind.OTHER
    }

    fun isQueueBranch(kind: BranchKind): Boolean = kind == BranchKind.BUG || kind == BranchKind.FEAT

    fun encodeBranchForRawUrl(branchName: String): String {
        return URLEncoder.encode(branchName, "UTF-8").replace("+", "%20")
    }

    fun buildRawManifestUrl(branchName: String, cacheBustToken: String = ""): String {
        val encoded = encodeBranchForRawUrl(branchName)
        val suffix = if (cacheBustToken.isNotBlank()) "?t=${encodeBranchForRawUrl(cacheBustToken)}" else ""
        return "https://raw.githubusercontent.com/${OtaUpdateManager.REPO_SLUG}/$encoded/$DEBUG_MANIFEST_PATH$suffix"
    }

    fun buildRawHotManifestUrl(branchName: String, cacheBustToken: String = ""): String {
        val encoded = encodeBranchForRawUrl(branchName)
        val suffix = if (cacheBustToken.isNotBlank()) "?t=${encodeBranchForRawUrl(cacheBustToken)}" else ""
        return "https://raw.githubusercontent.com/${OtaUpdateManager.REPO_SLUG}/$encoded/$DEBUG_HOT_MANIFEST_PATH$suffix"
    }

    private fun extractJsonString(json: String, key: String): String {
        val r = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val raw = r.find(json)?.groupValues?.get(1) ?: return ""
        return raw
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
            .replace("\\/", "/")
    }

    private fun extractJsonLong(json: String, key: String): Long? {
        val r = Regex("\"$key\"\\s*:\\s*(-?\\d+)")
        return r.find(json)?.groupValues?.get(1)?.toLongOrNull()
    }

    /**
     * Parses a hot-swap debug manifest (`assets/hot/debug/latest.json`) into the UI-facing
     * [OtaReleaseManifest] + hot-bundle metadata without adding any external JSON dependency.
     */
    fun parseHotManifestBuild(branchName: String, headSha: String, json: String): DebugBranchBuild? {
        val dexUrl = extractJsonString(json, "dexUrl")
        val sha256 = extractJsonString(json, "sha256")
        val versionName = extractJsonString(json, "versionName")
        val buildNumber = extractJsonLong(json, "buildNumber") ?: return null
        if (!dexUrl.startsWith("https://") || sha256.length != 64 || versionName.isBlank()) return null

        val commitSha = extractJsonString(json, "commitSha").ifBlank { headSha }
        val builtAtUtc = extractJsonString(json, "builtAtUtc")
        val sizeBytes = extractJsonLong(json, "sizeBytes") ?: 0L
        val minShellAbi = (extractJsonLong(json, "minShellAbiVersion") ?: 1L).toInt()
        val manifest = OtaReleaseManifest(
            versionCode = buildNumber,
            versionName = versionName,
            channel = extractJsonString(json, "channel").ifBlank { "debug" },
            commitSha = commitSha,
            builtAtUtc = builtAtUtc,
            branch = extractJsonString(json, "branch").ifBlank { branchName },
            apkPath = extractJsonString(json, "dexPath"),
            apkUrl = dexUrl,
            sha256 = sha256.lowercase(),
            sizeBytes = sizeBytes,
            releaseNotes = extractJsonString(json, "releaseNotes"),
            majorNativeUpdate = false,
            minNativeVersionCode = 0L,
            queueCreatedAtUtc = extractJsonString(json, "queueCreatedAtUtc"),
            baseCommitSha = extractJsonString(json, "baseCommitSha"),
            baseBranch = extractJsonString(json, "baseBranch"),
            queueState = extractJsonString(json, "queueState")
        )
        return DebugBranchBuild(
            branch = branchName,
            kind = classifyBranch(branchName),
            headSha = headSha,
            manifest = manifest,
            hotManifestJson = json,
            hotBuildNumber = buildNumber,
            minShellAbiVersion = minShellAbi,
            hotSizeBytes = sizeBytes,
            hotCommitSha = commitSha,
            isHotBundle = true
        )
    }

    /**
     * Pure-Kotlin parser for GitHub `/repos/{owner}/{repo}/branches` JSON array.
     * Avoids org.json dependencies so offline JVM unit tests work.
     */
    fun parseBranchesJson(json: String): List<GitHubBranchRef> {
        val result = ArrayList<GitHubBranchRef>()
        // Each entry contains `"name": "...", "commit": { "sha": "...", ... }`
        val objectRegex = Regex("""\{[^{}]*"name"\s*:\s*"([^"]+)"[^{}]*"commit"\s*:\s*\{[^{}]*"sha"\s*:\s*"([^"]+)"[^{}]*\}[^{}]*\}""")
        for (match in objectRegex.findAll(json)) {
            val name = match.groupValues[1].trim()
            val sha = match.groupValues[2].trim().take(7)
            if (name.isNotEmpty()) {
                result.add(GitHubBranchRef(name = name, headSha = sha))
            }
        }
        return result
    }

    fun queueOrderTimestamp(build: DebugBranchBuild): String {
        val m = build.manifest ?: return "9999-12-31T23:59:59Z"
        return m.queueCreatedAtUtc.takeIf { it.isNotBlank() }
            ?: m.builtAtUtc.takeIf { it.isNotBlank() }
            ?: "9999-12-31T23:59:59Z"
    }

    fun resolveQueueStatus(build: DebugBranchBuild): QueueStatus {
        val m = build.manifest ?: return QueueStatus.UNBUILT
        if (build.kind == BranchKind.DEFAULT) return QueueStatus.DEFAULT
        if (!isQueueBranch(build.kind)) return QueueStatus.NON_QUEUE
        return when (m.queueState.uppercase()) {
            "CONFLICT" -> QueueStatus.CONFLICT
            "NEEDS_REBASE" -> QueueStatus.NEEDS_REBASE
            else -> QueueStatus.READY
        }
    }

    /**
     * Assigns strict FIFO queue positions (1-based) to all built feat and bug branches
     * sorted by immutable `queueCreatedAtUtc` (never versionCode), so iterating on an older
     * unapproved branch never reorders or deadlocks the queue.
     */
    fun assignFifoQueue(branches: List<DebugBranchBuild>): List<DebugBranchBuild> {
        val queueEligible = branches
            .filter { isQueueBranch(it.kind) && it.manifest != null }
            .sortedWith(compareBy<DebugBranchBuild> { queueOrderTimestamp(it) }.thenBy { it.branch })

        val headBranch = queueEligible.firstOrNull()?.branch
        val positionByBranch = HashMap<String, Int>()
        queueEligible.forEachIndexed { index, b -> positionByBranch[b.branch] = index + 1 }

        return branches.map { b ->
            val pos = positionByBranch[b.branch]
            b.copy(
                queuePosition = pos,
                blockedByBranch = if (pos != null && pos > 1) headBranch else null,
                queueStatus = resolveQueueStatus(b)
            )
        }
    }

    fun canApprove(
        build: DebugBranchBuild,
        installedBranch: String,
        installedCommitSha: String
    ): Boolean {
        val m = build.manifest ?: return false
        if (build.queuePosition != 1) return false
        if (build.queueStatus == QueueStatus.CONFLICT) return false
        return installedBranch == build.branch &&
            installedCommitSha.isNotBlank() &&
            installedCommitSha == m.commitSha
    }

    fun canReject(build: DebugBranchBuild): Boolean {
        return build.queuePosition == 1 && isQueueBranch(build.kind)
    }

    fun sortBranches(branches: List<DebugBranchBuild>): List<DebugBranchBuild> {
        return assignFifoQueue(branches).sortedWith(
            compareBy<DebugBranchBuild> { it.queuePosition == null }
                .thenBy { it.queuePosition ?: Int.MAX_VALUE }
                .thenByDescending { it.manifest != null }
                .thenBy { branchSortRank(it.kind) }
                .thenByDescending { it.manifest?.versionCode ?: -1L }
                .thenBy { it.branch }
        )
    }

    fun buildPromoteDispatchPayload(
        action: PromoteAction,
        branch: String,
        expectedHeadSha: String
    ): String {
        val escAction = jsonEscape(action.value)
        val escBranch = jsonEscape(branch)
        val escSha = jsonEscape(expectedHeadSha)
        return """{"ref":"$DEFAULT_BRANCH","inputs":{"action":"$escAction","branch":"$escBranch","expected_head_sha":"$escSha"}}"""
    }

    private fun jsonEscape(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun branchSortRank(kind: BranchKind): Int = when (kind) {
        BranchKind.BUG -> 0
        BranchKind.FEAT -> 1
        BranchKind.DEFAULT -> 2
        BranchKind.CICD -> 3
        BranchKind.OTHER -> 4
    }

    fun fetchAvailableBranchBuilds(authToken: String? = null): Result<List<DebugBranchBuild>> {
        val branchesJson = httpGetText(BRANCHES_API_URL, "application/vnd.github+json", authToken)
            ?: return Result.failure(IllegalStateException("Unable to reach GitHub branches API"))

        val refs = try {
            parseBranchesJson(branchesJson)
        } catch (t: Throwable) {
            return Result.failure(IllegalStateException("Failed to parse branches list: ${t.message}"))
        }

        if (refs.isEmpty()) {
            return Result.success(emptyList())
        }

        val builds = refs.map { ref ->
            val hotUrl = buildRawHotManifestUrl(ref.name, ref.headSha)
            val hotJson = httpGetText(hotUrl, "application/json", null)
            val hotBuild = if (hotJson != null) {
                try {
                    parseHotManifestBuild(ref.name, ref.headSha, hotJson)
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
            if (hotBuild != null) {
                hotBuild
            } else {
                val manifestUrl = buildRawManifestUrl(ref.name, ref.headSha)
                val manifestJson = httpGetText(manifestUrl, "application/json", null)
                val manifest = if (manifestJson != null) {
                    try {
                        OtaManifestParser.parse(manifestJson)
                    } catch (_: Throwable) {
                        null
                    }
                } else {
                    null
                }
                DebugBranchBuild(
                    branch = ref.name,
                    kind = classifyBranch(ref.name),
                    headSha = ref.headSha,
                    manifest = manifest
                )
            }
        }
        return Result.success(sortBranches(builds))
    }

    fun dispatchPromoteWorkflow(
        action: PromoteAction,
        branch: String,
        expectedHeadSha: String,
        authToken: String
    ): Result<Unit> {
        val cleanToken = authToken.trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(IllegalStateException("Add a GitHub PAT (Actions: Read & Write) in the key icon first"))
        }
        var conn: HttpURLConnection? = null
        return try {
            val payload = buildPromoteDispatchPayload(action, branch, expectedHeadSha)
            conn = (URL(PROMOTE_DISPATCH_API_URL).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            conn.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NO_CONTENT || code in 200..299) {
                Result.success(Unit)
            } else {
                val errBody = try {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                } catch (_: Throwable) {
                    ""
                }
                val hint = when (code) {
                    401 -> "Token rejected (401). Check your GitHub PAT."
                    403 -> "Forbidden (403). Grant Actions: Read & Write on VeryInterestingCamera."
                    404 -> "Workflow not found (404). Ensure promote-branch.yml is on $DEFAULT_BRANCH."
                    else -> "GitHub API HTTP $code"
                }
                Result.failure(IllegalStateException(if (errBody.isNotBlank()) "$hint" else hint))
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("Dispatch failed: ${t.message ?: "network error"}"))
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpGetText(urlStr: String, accept: String, authToken: String?): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cache-Control", "no-cache")
                if (!authToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer ${authToken.trim()}")
                }
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
