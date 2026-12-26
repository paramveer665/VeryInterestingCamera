package com.veryinterestingcam.app.hotswap

data class HotPayloadManifest(
    val schemaVersion: Int = 1,
    val channel: String,
    val branch: String,
    val commitSha: String,
    val versionName: String,
    val buildNumber: Long,
    val builtAtUtc: String = "",
    val minShellAbiVersion: Int = 1,
    val dexPath: String = "",
    val dexUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val signature: String,
    val releaseNotes: String = "",
    val queueCreatedAtUtc: String = "",
    val baseBranch: String = "",
    val baseCommitSha: String = "",
    val queueState: String = ""
) {
    /** Deterministic slot identifier safe for filesystem paths. */
    fun payloadId(): String {
        val safeBranch = branch.replace(Regex("[^A-Za-z0-9._-]+"), "_").take(40)
        val safeSha = commitSha.replace(Regex("[^A-Za-z0-9]+"), "").take(12).ifBlank { "unknown" }
        return "${channel}_${safeBranch}_b${buildNumber}_$safeSha"
    }
}

/**
 * Pure-Kotlin JSON parser and canonical signing-payload serializer for `assets/hot/.../latest.json`.
 */
object HotBundleManifestParser {

    fun canonicalSigningPayload(manifest: HotPayloadManifest): String {
        val sha = manifest.sha256.trim().lowercase()
        return "vicam-hot-v1" +
            "|channel=${manifest.channel.trim()}" +
            "|branch=${manifest.branch.trim()}" +
            "|commit=${manifest.commitSha.trim()}" +
            "|version=${manifest.versionName.trim()}" +
            "|build=${manifest.buildNumber}" +
            "|minShellAbi=${manifest.minShellAbiVersion}" +
            "|size=${manifest.sizeBytes}" +
            "|sha256=$sha"
    }

    @Suppress("UNCHECKED_CAST")
    fun parse(json: String): HotPayloadManifest {
        val map = Parser(json).parseValue() as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected JSON object in hot-swap manifest")
        val channel = (map["channel"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing channel in hot-swap manifest")
        val branch = (map["branch"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing branch in hot-swap manifest")
        val commitSha = (map["commitSha"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing commitSha in hot-swap manifest")
        val versionName = (map["versionName"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing versionName in hot-swap manifest")
        val buildNumber = (map["buildNumber"] as? Number)?.toLong()
            ?: throw IllegalArgumentException("Missing buildNumber in hot-swap manifest")
        val dexUrl = (map["dexUrl"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing dexUrl in hot-swap manifest")
        val sha256 = (map["sha256"] as? String)?.trim()?.lowercase()?.takeIf { it.length == 64 }
            ?: throw IllegalArgumentException("Missing or invalid sha256 in hot-swap manifest")
        val sizeBytes = (map["sizeBytes"] as? Number)?.toLong()
            ?: throw IllegalArgumentException("Missing sizeBytes in hot-swap manifest")
        val signature = (map["signature"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing signature in hot-swap manifest")

        return HotPayloadManifest(
            schemaVersion = (map["schemaVersion"] as? Number)?.toInt() ?: 1,
            channel = channel,
            branch = branch,
            commitSha = commitSha,
            versionName = versionName,
            buildNumber = buildNumber,
            builtAtUtc = (map["builtAtUtc"] as? String).orEmpty(),
            minShellAbiVersion = (map["minShellAbiVersion"] as? Number)?.toInt() ?: 1,
            dexPath = (map["dexPath"] as? String).orEmpty(),
            dexUrl = dexUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            signature = signature,
            releaseNotes = (map["releaseNotes"] as? String).orEmpty(),
            queueCreatedAtUtc = (map["queueCreatedAtUtc"] as? String).orEmpty(),
            baseBranch = (map["baseBranch"] as? String).orEmpty(),
            baseCommitSha = (map["baseCommitSha"] as? String).orEmpty(),
            queueState = (map["queueState"] as? String).orEmpty()
        )
    }

    internal class Parser(private val src: String) {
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
