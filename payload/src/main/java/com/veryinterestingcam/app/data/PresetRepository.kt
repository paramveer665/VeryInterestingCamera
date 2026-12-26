package com.veryinterestingcam.app.data

import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.color.Lut3DGenerator
import com.veryinterestingcam.app.model.BuiltInPresets
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.PresetSource
import java.io.File
import java.util.UUID

/**
 * Persists custom presets (presets.json) and attached 3D LUTs (luts/<file>.cube) on device storage.
 * Takes a root directory directly so it is cleanly testable on JVM without Context mocks.
 */
class PresetRepository(private val rootDir: File) {

    private val presetsDir = File(rootDir, "presets")
    private val lutsDir = File(presetsDir, "luts")
    private val presetsFile = File(presetsDir, "presets.json")
    private val lutCache = LinkedHashMap<String, Lut3D>()

    init {
        presetsDir.mkdirs()
        lutsDir.mkdirs()
    }

    /**
     * Returns built-in presets (merged with any live-synced remote presets by id)
     * followed by all saved user presets (taste profiles, LUT matches, custom).
     */
    fun loadAllPresets(remotePresets: List<CameraPreset> = emptyList()): List<CameraPreset> {
        val builtins = BuiltInPresets.all().toMutableList()
        for (remote in remotePresets) {
            val normalized = remote.normalized()
            val idx = builtins.indexOfFirst { it.id == normalized.id }
            if (idx >= 0) {
                builtins[idx] = normalized
            } else {
                builtins.add(normalized)
            }
        }
        val customs = loadCustomPresets()
        return builtins + customs
    }

    fun loadCustomPresets(): List<CameraPreset> {
        if (!presetsFile.exists()) return emptyList()
        return try {
            val raw = presetsFile.readText(Charsets.UTF_8)
            PresetJsonCodec.decodePresetList(raw)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveCustomPreset(preset: CameraPreset, lut3D: Lut3D? = null): CameraPreset {
        val normalized = preset.normalized()
        var finalPreset = normalized

        if (lut3D != null) {
            val lutName = normalized.customLutFileName ?: "${normalized.id}.cube"
            val lutFile = File(lutsDir, lutName)
            lutFile.writeText(lut3D.toCubeString(), Charsets.UTF_8)
            lutCache[lutName] = lut3D
            finalPreset = normalized.copy(customLutFileName = lutName)
        }

        val existing = loadCustomPresets().toMutableList()
        val idx = existing.indexOfFirst { it.id == finalPreset.id }
        if (idx >= 0) {
            existing[idx] = finalPreset
        } else {
            existing.add(0, finalPreset)
        }
        persistCustomList(existing)
        return finalPreset
    }

    fun deleteCustomPreset(presetId: String): Boolean {
        val existing = loadCustomPresets().toMutableList()
        val removed = existing.firstOrNull { it.id == presetId } ?: return false
        existing.removeAll { it.id == presetId }
        persistCustomList(existing)

        removed.customLutFileName?.let { fileName ->
            lutCache.remove(fileName)
            File(lutsDir, fileName).delete()
        }
        return true
    }

    fun duplicatePreset(source: CameraPreset, newName: String = "${source.name} COPY"): CameraPreset {
        val newId = "custom_${UUID.randomUUID().toString().take(8)}"
        val copyLut = source.customLutFileName?.let { loadLutForPreset(source) }
        val dup = source.copy(
            id = newId,
            name = newName.uppercase(),
            source = PresetSource.CUSTOM,
            customLutFileName = if (copyLut != null) "$newId.cube" else null,
            createdAtEpochMs = System.currentTimeMillis()
        )
        return saveCustomPreset(dup, copyLut)
    }

    fun loadLutForPreset(preset: CameraPreset): Lut3D? {
        val fileName = preset.customLutFileName ?: return null
        lutCache[fileName]?.let { return it }
        val file = File(lutsDir, fileName)
        if (!file.exists()) return null
        return try {
            val parsed = Lut3D.parseCube(file.readText(Charsets.UTF_8))
            lutCache[fileName] = parsed
            parsed
        } catch (_: Throwable) {
            null
        }
    }

    fun importCubePreset(cubeText: String, fallbackName: String): CameraPreset {
        val lut = Lut3D.parseCube(cubeText)
        val cleanName = fallbackName.ifBlank { lut.title }.uppercase()
        val id = "cube_${UUID.randomUUID().toString().take(8)}"
        val preset = CameraPreset(
            id = id,
            name = cleanName,
            subtitle = "Imported ${lut.size}³ .cube LUT",
            source = PresetSource.IMPORTED_CUBE,
            accentColorHex = 0xFF38BDF8,
            paletteHex = listOf(0xFF141517, 0xFF334155, 0xFF64748B, 0xFF38BDF8, 0xFFEDEAE2),
            grade = com.veryinterestingcam.app.model.ColorGradeParams(lutStrength = 1.0f),
            customLutFileName = "$id.cube",
            createdAtEpochMs = System.currentTimeMillis(),
            tasteSummary = "External Adobe .cube 3D LUT (${lut.size}³)"
        )
        return saveCustomPreset(preset, lut)
    }

    fun exportPresetCubeString(preset: CameraPreset, size: Int = 17): String {
        val existingLut = loadLutForPreset(preset)
        return if (existingLut != null) {
            existingLut.toCubeString()
        } else {
            Lut3DGenerator.generateFromGrade(preset.grade, size = size, title = preset.name).toCubeString()
        }
    }

    private fun persistCustomList(list: List<CameraPreset>) {
        presetsDir.mkdirs()
        presetsFile.writeText(PresetJsonCodec.encodePresetList(list), Charsets.UTF_8)
    }
}
