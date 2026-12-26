package com.veryinterestingcam.app.hotswap

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Pure-Kotlin HTTPS fetcher for signed hot-swap `.dex` bundles and rare Shell APKs.
 */
object HotBundleDownloader {

    const val REPO_SLUG = "paramveer665/VeryInterestingCamera"
    const val DEFAULT_BRANCH = "feat/very-interesting-camera"
    const val RELEASE_HOT_MANIFEST_API_URL =
        "https://api.github.com/repos/$REPO_SLUG/contents/assets/hot/release/latest.json"
    const val RELEASE_HOT_MANIFEST_RAW_URL =
        "https://raw.githubusercontent.com/$REPO_SLUG/$DEFAULT_BRANCH/assets/hot/release/latest.json"

    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 12000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30000
    private const val USER_AGENT = "VeryInterestingCamera-HotSwap"
    private const val MAX_DEX_BYTES = 16L * 1024L * 1024L // 16 MB safety cap

    fun buildBranchHotManifestUrl(branchName: String, cacheBust: Long = System.currentTimeMillis()): String {
        val encoded = URLEncoder.encode(branchName, "UTF-8").replace("+", "%20")
        return "https://raw.githubusercontent.com/$REPO_SLUG/$encoded/assets/hot/debug/latest.json?t=$cacheBust"
    }

    fun fetchReleaseManifestJson(): String? {
        val bust = System.currentTimeMillis()
        val urls = listOf(
            RELEASE_HOT_MANIFEST_API_URL,
            "$RELEASE_HOT_MANIFEST_RAW_URL?t=$bust"
        )
        for (u in urls) {
            val text = httpGetText(u, "application/vnd.github.raw+json")
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    fun fetchDebugBranchManifestJson(branchName: String): String? {
        val url = buildBranchHotManifestUrl(branchName)
        return httpGetText(url, "application/json")
    }

    fun downloadDexBytes(
        manifest: HotPayloadManifest,
        onProgress: (Float) -> Unit = {}
    ): ByteArray {
        val urlStr = manifest.dexUrl
        if (!urlStr.startsWith("https://")) {
            throw SecurityException("Refusing non-HTTPS hot-swap DEX URL")
        }
        if (manifest.sizeBytes > MAX_DEX_BYTES) {
            throw SecurityException("Hot-swap DEX exceeds maximum allowed size (${manifest.sizeBytes} bytes)")
        }
        val cacheBusted = if (urlStr.contains("?")) "$urlStr&v=${manifest.buildNumber}" else "$urlStr?v=${manifest.buildNumber}"
        val conn = openFollowingRedirects(cacheBusted, "application/octet-stream, */*", DOWNLOAD_READ_TIMEOUT_MS)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${conn.responseCode} downloading hot-swap bundle")
            }
            val total = if (conn.contentLengthLong > 0L) conn.contentLengthLong else manifest.sizeBytes
            if (total > MAX_DEX_BYTES) {
                throw SecurityException("Remote hot-swap DEX too large ($total bytes)")
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var readSoFar = 0L
            var lastReported = -1f
            BufferedInputStream(conn.inputStream).use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    readSoFar += n
                    if (readSoFar > MAX_DEX_BYTES) {
                        throw SecurityException("Hot-swap DEX stream exceeded $MAX_DEX_BYTES bytes")
                    }
                    out.write(buf, 0, n)
                    if (total > 0L) {
                        val p = (readSoFar.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                        if (p - lastReported >= 0.03f) {
                            lastReported = p
                            onProgress(p)
                        }
                    }
                }
            }
            onProgress(1f)
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    fun downloadAndVerifyShellApk(
        apkUrl: String,
        expectedSha256: String,
        expectedSizeBytes: Long,
        versionName: String,
        versionCode: Long,
        targetDir: File,
        onProgress: (Float) -> Unit = {}
    ): File {
        if (!apkUrl.startsWith("https://")) {
            throw SecurityException("Refusing non-HTTPS shell APK URL")
        }
        val cleanSha = expectedSha256.trim().lowercase()
        if (cleanSha.length != 64) {
            throw SecurityException("Invalid shell APK SHA-256")
        }
        targetDir.mkdirs()
        targetDir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".apk") || f.name.endsWith(".part")) f.delete()
        }
        val finalFile = File(targetDir, "ViCamShell-v$versionName-b$versionCode.apk")
        val partFile = File(targetDir, "${finalFile.name}.part")
        val url = if (apkUrl.contains("?")) "$apkUrl&v=$versionCode" else "$apkUrl?v=$versionCode"
        val conn = openFollowingRedirects(url, "application/vnd.android.package-archive, */*", DOWNLOAD_READ_TIMEOUT_MS)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${conn.responseCode} downloading shell APK")
            }
            val total = if (conn.contentLengthLong > 0L) conn.contentLengthLong else expectedSizeBytes
            val buf = ByteArray(16 * 1024)
            var readSoFar = 0L
            var lastReported = -1f
            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        readSoFar += n
                        if (total > 0L) {
                            val p = (readSoFar.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                            if (p - lastReported >= 0.03f) {
                                lastReported = p
                                onProgress(p)
                            }
                        }
                    }
                    output.flush()
                }
            }
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }

        val actualSha = java.security.MessageDigest.getInstance("SHA-256").let { digest ->
            val streamBuf = ByteArray(16 * 1024)
            java.io.FileInputStream(partFile).use { fis ->
                while (true) {
                    val read = fis.read(streamBuf)
                    if (read <= 0) break
                    digest.update(streamBuf, 0, read)
                }
            }
            val bytes = digest.digest()
            val hexChars = "0123456789abcdef".toCharArray()
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                out[i * 2] = hexChars[v ushr 4]
                out[i * 2 + 1] = hexChars[v and 0x0F]
            }
            String(out)
        }
        if (actualSha != cleanSha) {
            partFile.delete()
            throw SecurityException("Shell APK SHA-256 mismatch")
        }
        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        onProgress(1f)
        return finalFile
    }

    private fun httpGetText(urlStr: String, accept: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(urlStr, accept, READ_TIMEOUT_MS)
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
