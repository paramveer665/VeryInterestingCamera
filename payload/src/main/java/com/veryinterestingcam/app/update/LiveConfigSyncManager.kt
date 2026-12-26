package com.veryinterestingcam.app.update

import com.veryinterestingcam.app.data.PresetJsonCodec
import com.veryinterestingcam.app.model.CameraPreset
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class LiveTuningConfig(
    val dialPxPerDetent: Float = 34f,
    val meterIntervalMs: Long = 160L,
    val highlightProtectBiasEv: Float = 0.5f,
    val defaultJpegQuality: Int = 95
) {
    fun normalized(): LiveTuningConfig = copy(
        dialPxPerDetent = dialPxPerDetent.coerceIn(18f, 64f),
        meterIntervalMs = meterIntervalMs.coerceIn(80L, 500L),
        highlightProtectBiasEv = highlightProtectBiasEv.coerceIn(0f, 1.2f),
        defaultJpegQuality = defaultJpegQuality.coerceIn(80, 100)
    )
}

data class LiveFeatureFlags(
    val hapticsEnabled: Boolean = true,
    val defaultHighlightProtect: Boolean = false,
    val defaultHistogramEnabled: Boolean = false,
    val defaultZebraEnabled: Boolean = false,
    val showMinorOtaBadge: Boolean = false
)

data class LiveConfigBundle(
    val configVersion: Int = 1,
    val minNativeVersionCode: Long = 1L,
    val updatedAtUtc: String = "",
    val commitSha: String = "",
    val note: String = "",
    val tuning: LiveTuningConfig = LiveTuningConfig(),
    val featureFlags: LiveFeatureFlags = LiveFeatureFlags(),
    val remotePresets: List<CameraPreset> = emptyList(),
    val gradeFunctionsGlslOverride: String? = null
)

/**
 * Pure-Kotlin silent background live-config sync manager.
 * Fetches presets, tuning parameters, feature flags, and optional validated GLSL shader overrides
 * from assets/live/config.json on GitHub without any user popup or APK reinstall.
 */
object LiveConfigSyncManager {

    const val REPO_SLUG = "paramveer665/VeryInterestingCamera"
    const val CONFIG_API_URL = "https://api.github.com/repos/$REPO_SLUG/contents/assets/live/config.json"
    const val CONFIG_RAW_FALLBACK_URL = "https://raw.githubusercontent.com/$REPO_SLUG/HEAD/assets/live/config.json"

    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 9000
    private const val USER_AGENT = "VeryInterestingCamera-LiveSync"
    private const val CACHE_DIR_NAME = "live_config"
    private const val CACHE_FILE_NAME = "config.json"

    @Suppress("UNCHECKED_CAST")
    fun parse(json: String): LiveConfigBundle {
        val root = Parser(json).parseValue() as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected JSON object in live config")
        val version = (root["configVersion"] as? Number)?.toInt() ?: 1
        val minNative = (root["minNativeVersionCode"] as? Number)?.toLong() ?: 1L
        val updatedAt = (root["updatedAtUtc"] as? String).orEmpty()
        val commitSha = (root["commitSha"] as? String).orEmpty()
        val note = (root["note"] as? String).orEmpty()

        val tm = root["tuning"] as? Map<String, Any?> ?: emptyMap()
        val tuning = LiveTuningConfig(
            dialPxPerDetent = (tm["dialPxPerDetent"] as? Number)?.toFloat() ?: 34f,
            meterIntervalMs = (tm["meterIntervalMs"] as? Number)?.toLong() ?: 160L,
            highlightProtectBiasEv = (tm["highlightProtectBiasEv"] as? Number)?.toFloat() ?: 0.5f,
            defaultJpegQuality = (tm["defaultJpegQuality"] as? Number)?.toInt() ?: 95
        ).normalized()

        val fm = root["featureFlags"] as? Map<String, Any?> ?: emptyMap()
        val flags = LiveFeatureFlags(
            hapticsEnabled = fm["hapticsEnabled"] as? Boolean ?: true,
            defaultHighlightProtect = fm["defaultHighlightProtect"] as? Boolean ?: false,
            defaultHistogramEnabled = fm["defaultHistogramEnabled"] as? Boolean ?: false,
            defaultZebraEnabled = fm["defaultZebraEnabled"] as? Boolean ?: false,
            showMinorOtaBadge = fm["showMinorOtaBadge"] as? Boolean ?: false
        )

        val remotePresets = parseRemotePresets(root["remotePresets"])

        val shadersMap = root["shaders"] as? Map<String, Any?>
        val glslOverride = (shadersMap?.get("gradeFunctionsGlsl") as? String)?.takeIf { it.isNotBlank() }

        return LiveConfigBundle(
            configVersion = version,
            minNativeVersionCode = minNative,
            updatedAtUtc = updatedAt,
            commitSha = commitSha,
            note = note,
            tuning = tuning,
            featureFlags = flags,
            remotePresets = remotePresets,
            gradeFunctionsGlslOverride = glslOverride
        )
    }

    private fun parseRemotePresets(raw: Any?): List<CameraPreset> {
        val list = raw as? List<Any?> ?: return emptyList()
        if (list.isEmpty()) return emptyList()
        val wrapped = "{\"schemaVersion\":1,\"presets\":${toJson(list)}}"
        return try {
            PresetJsonCodec.decodePresetList(wrapped)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun loadCached(filesDir: File): LiveConfigBundle? {
        val file = File(File(filesDir, CACHE_DIR_NAME), CACHE_FILE_NAME)
        if (!file.isFile) return null
        return try {
            parse(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    fun fetchAndCache(filesDir: File): LiveConfigBundle? {
        val raw = fetchTextWithFallback(listOf(CONFIG_API_URL, CONFIG_RAW_FALLBACK_URL)) ?: return null
        return try {
            val bundle = parse(raw)
            val dir = File(filesDir, CACHE_DIR_NAME).apply { mkdirs() }
            val tmp = File(dir, "$CACHE_FILE_NAME.tmp")
            val dest = File(dir, CACHE_FILE_NAME)
            tmp.writeText(raw, Charsets.UTF_8)
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            bundle
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchTextWithFallback(urls: List<String>): String? {
        for (u in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(u).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github.raw+json")
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            } catch (_: Throwable) {
                // Fall back to next URL
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun toJson(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Number -> value.toString()
        is String -> buildString {
            append('"')
            for (ch in value) {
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
        is List<*> -> value.joinToString(prefix = "[", postfix = "]", separator = ",") { toJson(it) }
        is Map<*, *> -> value.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "${toJson(k.toString())}:${toJson(v)}"
        }
        else -> toJson(value.toString())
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
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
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
            pos++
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
            if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected '\"' at $pos")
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
