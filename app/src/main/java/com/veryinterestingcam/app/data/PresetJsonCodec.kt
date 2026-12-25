package com.veryinterestingcam.app.data

import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.BurnInCameraSettings
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.FrameStyle
import com.veryinterestingcam.app.model.HslBandAdjustment
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.model.SplitToneParams
import java.util.Locale

/**
 * Pure-Kotlin JSON codec for CameraPreset lists (schema v1).
 * Zero external dependencies and zero Android org.json stubs, so unit tests run directly on JVM.
 */
object PresetJsonCodec {

    private const val SCHEMA_VERSION = 1

    fun encodePresetList(presets: List<CameraPreset>): String {
        val sb = StringBuilder(presets.size * 640 + 64)
        sb.append("{\"schemaVersion\":").append(SCHEMA_VERSION).append(",\"presets\":[")
        presets.forEachIndexed { idx, preset ->
            if (idx > 0) sb.append(',')
            appendPreset(sb, preset.normalized())
        }
        sb.append("]}")
        return sb.toString()
    }

    fun encodePreset(preset: CameraPreset): String {
        val sb = StringBuilder(640)
        appendPreset(sb, preset.normalized())
        return sb.toString()
    }

    @Suppress("UNCHECKED_CAST")
    fun decodePresetList(json: String): List<CameraPreset> {
        val root = Parser(json).parseValue() as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected JSON object at root")
        val arr = root["presets"] as? List<Any?>
            ?: throw IllegalArgumentException("Missing 'presets' array")
        return arr.mapNotNull { item ->
            (item as? Map<String, Any?>)?.let { mapToPreset(it) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun decodePreset(json: String): CameraPreset {
        val obj = Parser(json).parseValue() as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected JSON object")
        return mapToPreset(obj)
    }

    private fun appendPreset(sb: StringBuilder, p: CameraPreset) {
        sb.append('{')
        kv(sb, "id", p.id); sb.append(',')
        kv(sb, "name", p.name); sb.append(',')
        kv(sb, "subtitle", p.subtitle); sb.append(',')
        kv(sb, "source", p.source.name); sb.append(',')
        kvNum(sb, "accentColorHex", p.accentColorHex); sb.append(',')
        sb.append("\"paletteHex\":[")
        p.paletteHex.forEachIndexed { idx, v ->
            if (idx > 0) sb.append(',')
            sb.append(v)
        }
        sb.append("],\"grade\":")
        appendGrade(sb, p.grade)
        sb.append(",\"cameraSettings\":")
        appendCameraSettings(sb, p.cameraSettings)
        sb.append(',')
        if (p.customLutFileName != null) {
            kv(sb, "customLutFileName", p.customLutFileName)
        } else {
            sb.append("\"customLutFileName\":null")
        }
        sb.append(',')
        kvBool(sb, "isFavorite", p.isFavorite); sb.append(',')
        kvNum(sb, "createdAtEpochMs", p.createdAtEpochMs); sb.append(',')
        if (p.tasteSummary != null) {
            kv(sb, "tasteSummary", p.tasteSummary)
        } else {
            sb.append("\"tasteSummary\":null")
        }
        sb.append('}')
    }

    private fun appendGrade(sb: StringBuilder, g: ColorGradeParams) {
        sb.append('{')
        kvFloat(sb, "exposureEv", g.exposureEv); sb.append(',')
        kvFloat(sb, "contrast", g.contrast); sb.append(',')
        kvFloat(sb, "highlights", g.highlights); sb.append(',')
        kvFloat(sb, "shadows", g.shadows); sb.append(',')
        kvFloat(sb, "whites", g.whites); sb.append(',')
        kvFloat(sb, "blacks", g.blacks); sb.append(',')
        kvFloat(sb, "fade", g.fade); sb.append(',')
        kvFloat(sb, "highlightRolloff", g.highlightRolloff); sb.append(',')
        kvFloat(sb, "temperature", g.temperature); sb.append(',')
        kvFloat(sb, "tint", g.tint); sb.append(',')
        kvFloat(sb, "vibrance", g.vibrance); sb.append(',')
        kvFloat(sb, "saturation", g.saturation); sb.append(',')
        kvFloat(sb, "skinProtection", g.skinProtection); sb.append(',')
        kvBool(sb, "monochrome", g.monochrome); sb.append(',')
        sb.append("\"splitTone\":{")
        kvFloat(sb, "shadowHueDeg", g.splitTone.shadowHueDeg); sb.append(',')
        kvFloat(sb, "shadowStrength", g.splitTone.shadowStrength); sb.append(',')
        kvFloat(sb, "highlightHueDeg", g.splitTone.highlightHueDeg); sb.append(',')
        kvFloat(sb, "highlightStrength", g.splitTone.highlightStrength); sb.append(',')
        kvFloat(sb, "balance", g.splitTone.balance)
        sb.append("},\"hslBands\":[")
        g.hslBands.forEachIndexed { idx, band ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            kvFloat(sb, "h", band.hueShiftDeg); sb.append(',')
            kvFloat(sb, "s", band.saturation); sb.append(',')
            kvFloat(sb, "l", band.luminance)
            sb.append('}')
        }
        sb.append("],")
        kvFloat(sb, "grainAmount", g.grainAmount); sb.append(',')
        kvFloat(sb, "grainSize", g.grainSize); sb.append(',')
        kvFloat(sb, "halation", g.halation); sb.append(',')
        kvFloat(sb, "bloom", g.bloom); sb.append(',')
        kvFloat(sb, "vignette", g.vignette); sb.append(',')
        kvFloat(sb, "clarity", g.clarity); sb.append(',')
        kvFloat(sb, "lutStrength", g.lutStrength)
        sb.append('}')
    }

    private fun appendCameraSettings(sb: StringBuilder, c: BurnInCameraSettings) {
        sb.append('{')
        kv(sb, "aspectRatio", c.aspectRatio.name); sb.append(',')
        kvFloat(sb, "defaultEvBias", c.defaultEvBias); sb.append(',')
        kv(sb, "frameStyle", c.frameStyle.name); sb.append(',')
        kvBool(sb, "burnDateStamp", c.burnDateStamp)
        sb.append('}')
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapToPreset(m: Map<String, Any?>): CameraPreset {
        val source = enumOrDefault(m["source"] as? String, PresetSource.CUSTOM)
        val palette = (m["paletteHex"] as? List<Any?>)?.mapNotNull { (it as? Number)?.toLong() }
            ?: listOf(0xFFFF5420)
        val gm = m["grade"] as? Map<String, Any?> ?: emptyMap()
        val stm = gm["splitTone"] as? Map<String, Any?> ?: emptyMap()
        val hslRaw = gm["hslBands"] as? List<Any?> ?: emptyList()
        val hslBands = List(HslBandAdjustment.BAND_COUNT) { idx ->
            val bm = hslRaw.getOrNull(idx) as? Map<String, Any?>
            if (bm == null) HslBandAdjustment()
            else HslBandAdjustment(
                hueShiftDeg = bm.float("h", 0f),
                saturation = bm.float("s", 0f),
                luminance = bm.float("l", 0f)
            )
        }
        val grade = ColorGradeParams(
            exposureEv = gm.float("exposureEv", 0f),
            contrast = gm.float("contrast", 0f),
            highlights = gm.float("highlights", 0f),
            shadows = gm.float("shadows", 0f),
            whites = gm.float("whites", 0f),
            blacks = gm.float("blacks", 0f),
            fade = gm.float("fade", 0f),
            highlightRolloff = gm.float("highlightRolloff", 0.30f),
            temperature = gm.float("temperature", 0f),
            tint = gm.float("tint", 0f),
            vibrance = gm.float("vibrance", 0f),
            saturation = gm.float("saturation", 0f),
            skinProtection = gm.float("skinProtection", 0.35f),
            monochrome = gm["monochrome"] as? Boolean ?: false,
            splitTone = SplitToneParams(
                shadowHueDeg = stm.float("shadowHueDeg", 210f),
                shadowStrength = stm.float("shadowStrength", 0f),
                highlightHueDeg = stm.float("highlightHueDeg", 42f),
                highlightStrength = stm.float("highlightStrength", 0f),
                balance = stm.float("balance", 0f)
            ),
            hslBands = hslBands,
            grainAmount = gm.float("grainAmount", 0f),
            grainSize = gm.float("grainSize", 1.0f),
            halation = gm.float("halation", 0f),
            bloom = gm.float("bloom", 0f),
            vignette = gm.float("vignette", 0f),
            clarity = gm.float("clarity", 0f),
            lutStrength = gm.float("lutStrength", 1.0f)
        )
        val cm = m["cameraSettings"] as? Map<String, Any?> ?: emptyMap()
        val settings = BurnInCameraSettings(
            aspectRatio = enumOrDefault(cm["aspectRatio"] as? String, AspectRatioMode.RATIO_4_3),
            defaultEvBias = cm.float("defaultEvBias", 0f),
            frameStyle = enumOrDefault(cm["frameStyle"] as? String, FrameStyle.NONE),
            burnDateStamp = cm["burnDateStamp"] as? Boolean ?: false
        )
        return CameraPreset(
            id = m["id"] as? String ?: "custom_preset",
            name = m["name"] as? String ?: "CUSTOM",
            subtitle = m["subtitle"] as? String ?: "",
            source = source,
            accentColorHex = (m["accentColorHex"] as? Number)?.toLong() ?: 0xFFFF5420,
            paletteHex = palette,
            grade = grade,
            cameraSettings = settings,
            customLutFileName = m["customLutFileName"] as? String,
            isFavorite = m["isFavorite"] as? Boolean ?: false,
            createdAtEpochMs = (m["createdAtEpochMs"] as? Number)?.toLong() ?: 0L,
            tasteSummary = m["tasteSummary"] as? String
        ).normalized()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, fallback: T): T {
        if (name.isNullOrEmpty()) return fallback
        return try {
            enumValueOf<T>(name)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }

    private fun Map<String, Any?>.float(key: String, default: Float): Float =
        (this[key] as? Number)?.toFloat() ?: default

    private fun kv(sb: StringBuilder, key: String, value: String) {
        sb.append('"').append(escape(key)).append("\":\"").append(escape(value)).append('"')
    }

    private fun kvBool(sb: StringBuilder, key: String, value: Boolean) {
        sb.append('"').append(escape(key)).append("\":").append(value)
    }

    private fun kvNum(sb: StringBuilder, key: String, value: Long) {
        sb.append('"').append(escape(key)).append("\":").append(value)
    }

    private fun kvFloat(sb: StringBuilder, key: String, value: Float) {
        val safe = if (value.isFinite()) value else 0f
        sb.append('"').append(escape(key)).append("\":")
            .append(String.format(Locale.US, "%.5f", safe))
    }

    private fun escape(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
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
                val value = parseValue()
                map[key] = value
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
