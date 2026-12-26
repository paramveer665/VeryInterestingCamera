package com.veryinterestingcam.app.update

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class OtaReleaseManifest(
    val versionCode: Long,
    val versionName: String,
    val channel: String,
    val commitSha: String,
    val builtAtUtc: String,
    val branch: String,
    val apkPath: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotes: String,
    val majorNativeUpdate: Boolean = false,
    val minNativeVersionCode: Long = 0L,
    val queueCreatedAtUtc: String = "",
    val baseCommitSha: String = "",
    val baseBranch: String = "",
    val queueState: String = ""
)

sealed class OtaCheckResult {
    data class UpdateAvailable(val manifest: OtaReleaseManifest) : OtaCheckResult()
    data class UpToDate(val manifest: OtaReleaseManifest) : OtaCheckResult()
    data class Error(val message: String) : OtaCheckResult()
}

/**
 * Pure-Kotlin JSON parser for assets/releases/latest.json (zero org.json stubs needed in JVM tests).
 */
object OtaManifestParser {

    @Suppress("UNCHECKED_CAST")
    fun parse(json: String): OtaReleaseManifest {
        val map = Parser(json).parseValue() as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected JSON object in OTA manifest")
        val versionCode = (map["versionCode"] as? Number)?.toLong()
            ?: throw IllegalArgumentException("Missing versionCode in OTA manifest")
        val versionName = (map["versionName"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing versionName in OTA manifest")
        val apkUrl = (map["apkUrl"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing apkUrl in OTA manifest")
        val sha256 = (map["sha256"] as? String)?.trim()?.lowercase()
            ?: throw IllegalArgumentException("Missing sha256 in OTA manifest")
        return OtaReleaseManifest(
            versionCode = versionCode,
            versionName = versionName,
            channel = (map["channel"] as? String).orEmpty(),
            commitSha = (map["commitSha"] as? String).orEmpty(),
            builtAtUtc = (map["builtAtUtc"] as? String).orEmpty(),
            branch = (map["branch"] as? String).orEmpty(),
            apkPath = (map["apkPath"] as? String).orEmpty(),
            apkUrl = apkUrl,
            sha256 = sha256,
            sizeBytes = (map["sizeBytes"] as? Number)?.toLong() ?: 0L,
            releaseNotes = (map["releaseNotes"] as? String).orEmpty(),
            majorNativeUpdate = map["majorNativeUpdate"] as? Boolean ?: false,
            minNativeVersionCode = (map["minNativeVersionCode"] as? Number)?.toLong() ?: 0L,
            queueCreatedAtUtc = (map["queueCreatedAtUtc"] as? String).orEmpty(),
            baseCommitSha = (map["baseCommitSha"] as? String).orEmpty(),
            baseBranch = (map["baseBranch"] as? String).orEmpty(),
            queueState = (map["queueState"] as? String).orEmpty()
        )
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val c = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                else -> if (c == '-' || c.isDigit()) parseNumber()
                else throw IllegalArgumentException("Unexpected char '$c' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at $pos")
                }
                pos++
                map[key] = parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == '}') { pos++; return map }
                throw IllegalArgumentException("Expected ',' or '}' at $pos")
            }
            throw IllegalArgumentException("Unterminated JSON object")
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return list }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == ']') { pos++; return list }
                throw IllegalArgumentException("Expected ',' or ']' at $pos")
            }
            throw IllegalArgumentException("Unterminated JSON array")
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') {
                throw IllegalArgumentException("Expected '\"' at $pos")
            }
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun expectLiteral(lit: String, value: Any?): Any? {
            if (!src.startsWith(lit, pos)) throw IllegalArgumentException("Expected $lit at $pos")
            pos += lit.length
            return value
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}

/**
 * Pure-Kotlin OTA update checker, streaming downloader, and SHA-256 verifier
 * wired directly to GitHub Actions CI-published assets/releases/latest.json.
 */
object OtaUpdateManager {

    const val REPO_SLUG = "paramveer665/VeryInterestingCamera"
    const val MANIFEST_API_URL = "https://api.github.com/repos/$REPO_SLUG/contents/assets/releases/latest.json"
    const val MANIFEST_RAW_FALLBACK_URL = "https://raw.githubusercontent.com/$REPO_SLUG/HEAD/assets/releases/latest.json"

    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 10000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30000
    private const val USER_AGENT = "VeryInterestingCamera-OTA"

    fun isUpdateAvailable(installedVersionCode: Long, manifest: OtaReleaseManifest): Boolean {
        return manifest.versionCode > installedVersionCode &&
            manifest.apkUrl.startsWith("https://") &&
            manifest.sha256.length == 64
    }

    fun isMajorUpdate(installedVersionCode: Long, manifest: OtaReleaseManifest): Boolean {
        return isUpdateAvailable(installedVersionCode, manifest) &&
            (manifest.majorNativeUpdate || manifest.minNativeVersionCode > installedVersionCode)
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val bytes = digest.digest()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun verifySha256(file: File, expectedHex: String): Boolean {
        val cleanExpected = expectedHex.trim().lowercase()
        if (cleanExpected.length != 64 || !file.isFile) return false
        return computeSha256Hex(file) == cleanExpected
    }

    fun checkForUpdate(installedVersionCode: Long): OtaCheckResult {
        val json = fetchTextWithFallback(
            urls = listOf(MANIFEST_API_URL, MANIFEST_RAW_FALLBACK_URL),
            acceptHeader = "application/vnd.github.raw+json"
        ) ?: return OtaCheckResult.Error("Unable to reach GitHub OTA feed")

        return try {
            val manifest = OtaManifestParser.parse(json)
            if (isUpdateAvailable(installedVersionCode, manifest)) {
                OtaCheckResult.UpdateAvailable(manifest)
            } else {
                OtaCheckResult.UpToDate(manifest)
            }
        } catch (t: Throwable) {
            OtaCheckResult.Error("Invalid OTA manifest: ${t.message ?: "parse error"}")
        }
    }

    fun downloadAndVerifyApk(
        manifest: OtaReleaseManifest,
        targetDir: File,
        onProgress: (Float) -> Unit = {},
        allowHeadFallback: Boolean = true
    ): File {
        if (!manifest.apkUrl.startsWith("https://")) {
            throw SecurityException("Refusing non-HTTPS OTA download URL")
        }
        if (manifest.sha256.trim().length != 64) {
            throw SecurityException("Missing valid SHA-256 digest in OTA manifest")
        }

        targetDir.mkdirs()
        targetDir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".apk") || f.name.endsWith(".part")) {
                f.delete()
            }
        }

        val finalName = "VeryInterestingCamera-v${manifest.versionName}-b${manifest.versionCode}.apk"
        val finalFile = File(targetDir, finalName)
        val partFile = File(targetDir, "$finalName.part")

        val candidates = buildList {
            add("${manifest.apkUrl}?v=${manifest.versionCode}")
            if (allowHeadFallback && manifest.apkPath.isNotBlank()) {
                add("https://raw.githubusercontent.com/$REPO_SLUG/HEAD/${manifest.apkPath}?v=${manifest.versionCode}")
            }
        }

        var lastError: Throwable? = null
        var downloaded = false
        for (urlStr in candidates) {
            try {
                streamUrlToFile(urlStr, partFile, manifest.sizeBytes, onProgress)
                downloaded = true
                break
            } catch (t: Throwable) {
                partFile.delete()
                lastError = t
            }
        }

        if (!downloaded) {
            throw lastError ?: IllegalStateException("OTA APK download failed")
        }

        if (!verifySha256(partFile, manifest.sha256)) {
            partFile.delete()
            throw SecurityException("APK SHA-256 checksum mismatch")
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        onProgress(1f)
        return finalFile
    }

    private fun fetchTextWithFallback(urls: List<String>, acceptHeader: String): String? {
        for (u in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = openFollowingRedirects(
                    urlStr = u,
                    accept = acceptHeader,
                    readTimeoutMs = READ_TIMEOUT_MS
                )
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            } catch (_: Throwable) {
                // Try fallback URL
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun streamUrlToFile(
        urlStr: String,
        dest: File,
        expectedBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        val conn = openFollowingRedirects(
            urlStr = urlStr,
            accept = "application/vnd.android.package-archive, application/octet-stream, */*",
            readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS
        )
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${conn.responseCode} downloading OTA APK")
            }
            val total = if (conn.contentLengthLong > 0L) conn.contentLengthLong else expectedBytes
            var readSoFar = 0L
            var lastReported = -1f
            val buf = ByteArray(16 * 1024)
            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(dest).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        readSoFar += n
                        if (total > 0L) {
                            val p = (readSoFar.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                            if (p - lastReported >= 0.02f) {
                                lastReported = p
                                onProgress(p)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (readSoFar <= 0L) {
                throw IllegalStateException("Downloaded empty OTA APK")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(
        urlStr: String,
        accept: String,
        readTimeoutMs: Int,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var current = urlStr
        repeat(maxRedirects + 1) {
            val url = URL(current)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                current = URL(url, loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects fetching $urlStr")
    }
}
