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

data class GitHubBranchRef(
    val name: String,
    val headSha: String
)

data class DebugBranchBuild(
    val branch: String,
    val kind: BranchKind,
    val headSha: String,
    val manifest: OtaReleaseManifest?
)

/**
 * Pure-Kotlin discovery manager for branch-aware Debug OTA updates.
 * Queries GitHub's Branches API (1 call) and fetches each branch's
 * `assets/debug/latest.json` directly from raw.githubusercontent.com
 * (no rate limit, zero merges required to test any bug or feat branch).
 */
object DebugBranchOtaManager {

    const val DEFAULT_BRANCH = "feat/very-interesting-camera"
    const val BRANCHES_API_URL =
        "https://api.github.com/repos/${OtaUpdateManager.REPO_SLUG}/branches?per_page=100"
    const val DEBUG_MANIFEST_PATH = "assets/debug/latest.json"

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

    fun encodeBranchForRawUrl(branchName: String): String {
        return URLEncoder.encode(branchName, "UTF-8").replace("+", "%20")
    }

    fun buildRawManifestUrl(branchName: String, cacheBustToken: String = ""): String {
        val encoded = encodeBranchForRawUrl(branchName)
        val suffix = if (cacheBustToken.isNotBlank()) "?t=${encodeBranchForRawUrl(cacheBustToken)}" else ""
        return "https://raw.githubusercontent.com/${OtaUpdateManager.REPO_SLUG}/$encoded/$DEBUG_MANIFEST_PATH$suffix"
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

    fun sortBranches(branches: List<DebugBranchBuild>): List<DebugBranchBuild> {
        return branches.sortedWith(
            compareByDescending<DebugBranchBuild> { it.manifest != null }
                .thenByDescending { it.manifest?.versionCode ?: -1L }
                .thenBy { branchSortRank(it.kind) }
                .thenBy { it.branch }
        )
    }

    private fun branchSortRank(kind: BranchKind): Int = when (kind) {
        BranchKind.BUG -> 0
        BranchKind.FEAT -> 1
        BranchKind.DEFAULT -> 2
        BranchKind.CICD -> 3
        BranchKind.OTHER -> 4
    }

    fun fetchAvailableBranchBuilds(): Result<List<DebugBranchBuild>> {
        val branchesJson = httpGetText(BRANCHES_API_URL, "application/vnd.github+json")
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
            val manifestUrl = buildRawManifestUrl(ref.name, ref.headSha)
            val manifestJson = httpGetText(manifestUrl, "application/json")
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
        return Result.success(sortBranches(builds))
    }

    private fun httpGetText(urlStr: String, accept: String): String? {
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
