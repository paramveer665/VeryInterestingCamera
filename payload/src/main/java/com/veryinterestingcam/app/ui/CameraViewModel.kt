package com.veryinterestingcam.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veryinterestingcam.app.color.BeforeAfterLutCalibrator
import com.veryinterestingcam.app.color.CpuBurnInProcessor
import com.veryinterestingcam.app.color.LightMeterTelemetry
import com.veryinterestingcam.app.color.Lut3D
import com.veryinterestingcam.app.color.MultiPhotoTasteExtractor
import com.veryinterestingcam.app.color.RgbImage
import com.veryinterestingcam.app.data.MediaStoreRepository
import com.veryinterestingcam.app.data.PresetRepository
import com.veryinterestingcam.app.gl.ImageBurnInProcessor
import com.veryinterestingcam.app.imaging.BitmapImageAdapter
import com.veryinterestingcam.app.model.AspectRatioMode
import com.veryinterestingcam.app.model.BeforeAfterCalibrationResult
import com.veryinterestingcam.app.model.BuiltInPresets
import com.veryinterestingcam.app.model.CameraPreset
import com.veryinterestingcam.app.model.CapturedPhotoItem
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.FlashModeOption
import com.veryinterestingcam.app.model.FrameStyle
import com.veryinterestingcam.app.model.GridMode
import com.veryinterestingcam.app.model.PresetSource
import com.veryinterestingcam.app.model.TasteAnalysisResult
import com.veryinterestingcam.host.ActivePayloadInfo
import com.veryinterestingcam.host.HostAbi
import com.veryinterestingcam.host.HotSwapController
import com.veryinterestingcam.app.update.DebugBranchBuild
import com.veryinterestingcam.app.update.DebugBranchOtaManager
import com.veryinterestingcam.app.update.DebugTokenStore
import com.veryinterestingcam.app.update.LiveConfigBundle
import com.veryinterestingcam.app.update.PromoteAction
import com.veryinterestingcam.app.update.LiveConfigSyncManager
import com.veryinterestingcam.app.update.LiveFeatureFlags
import com.veryinterestingcam.app.update.LiveTuningConfig
import com.veryinterestingcam.app.update.OtaCheckResult
import com.veryinterestingcam.app.update.OtaReleaseManifest
import com.veryinterestingcam.app.update.OtaUpdateInstaller
import com.veryinterestingcam.app.update.OtaUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class AppScreen {
    CAMERA,
    TASTE_MATCH,
    PRESET_LAB,
    FILM_ROLL,
    DEBUG_VERSIONS
}

enum class DialMode(val label: String) {
    PRESET("PRESET"),
    EV("EV"),
    WARM("WARM"),
    GRAIN("GRAIN"),
    LUT("LUT"),
    ZOOM("ZOOM")
}

enum class TasteMode(val label: String) {
    MULTI_PHOTO("TASTE (1–5)"),
    BEFORE_AFTER("BEFORE / AFTER LUT")
}

data class CameraUiState(
    val currentScreen: AppScreen = AppScreen.CAMERA,
    val presets: List<CameraPreset> = BuiltInPresets.all(),
    val activePreset: CameraPreset = BuiltInPresets.all().first(),
    val activeLut: Lut3D? = null,
    // Live camera state
    val dialMode: DialMode = DialMode.PRESET,
    val evBias: Float = 0f,
    val supportsHardwareEv: Boolean = true,
    val highlightProtectEnabled: Boolean = false,
    val preProcessingMode: com.veryinterestingcam.app.model.PreProcessingMode = com.veryinterestingcam.app.model.PreProcessingMode.NATURAL_CLEAN,
    val aeAwbLocked: Boolean = false,
    val supportsRawDng: Boolean = false,
    val rawDngEnabled: Boolean = false,
    val saveCleanMaster: Boolean = false,
    val histogramEnabled: Boolean = false,
    val zebraEnabled: Boolean = false,
    val lightTelemetry: LightMeterTelemetry? = null,
    val zoomRatio: Float = 1.0f,
    val minZoom: Float = 1.0f,
    val maxZoom: Float = 5.0f,
    val flashMode: FlashModeOption = FlashModeOption.OFF,
    val hasFlash: Boolean = true,
    val gridMode: GridMode = GridMode.THIRDS,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int = 0,
    val isFrontCamera: Boolean = false,
    val soundEnabled: Boolean = true,
    val splitCompareEnabled: Boolean = false,
    val splitComparePosition: Float = 0.5f,
    val shutterPulse: Boolean = false,
    val isBurningCapture: Boolean = false,
    // Film roll
    val recentShots: List<CapturedPhotoItem> = emptyList(),
    val lastShotThumbnail: Bitmap? = null,
    // Taste matcher
    val tasteMode: TasteMode = TasteMode.MULTI_PHOTO,
    val selectedTasteUris: List<Uri> = emptyList(),
    val tasteThumbnails: List<Bitmap> = emptyList(),
    val tastePresetName: String = "My Taste",
    val isAnalyzingTaste: Boolean = false,
    val tasteResult: TasteAnalysisResult? = null,
    val tastePreviewOriginal: Bitmap? = null,
    val tastePreviewGraded: Bitmap? = null,
    // Before/After LUT calibration
    val beforeUri: Uri? = null,
    val afterUri: Uri? = null,
    val beforeThumb: Bitmap? = null,
    val afterThumb: Bitmap? = null,
    val lutPresetName: String = "Matched LUT",
    val isCalibratingLut: Boolean = false,
    val lutCalibrationResult: BeforeAfterCalibrationResult? = null,
    val lutMatchedPreview: Bitmap? = null,
    // Preset Lab
    val labDraftPreset: CameraPreset = BuiltInPresets.all().first(),
    val labDraftLut: Lut3D? = null,
    val labTestImage: RgbImage? = null,
    val labPreviewOriginal: Bitmap? = null,
    val labPreviewGraded: Bitmap? = null,
    // Silent Live Config Sync (updates presets, tuning, flags & GLSL shaders without reload)
    val liveConfigVersion: Int = 0,
    val liveTuning: LiveTuningConfig = LiveTuningConfig(),
    val liveFeatureFlags: LiveFeatureFlags = LiveFeatureFlags(),
    val liveGradeFunctionsGlslOverride: String? = null,
    // Pure in-app Hot-Swap Engine state & rare Shell APK updater
    val installedVersionName: String = "1.3.0",
    val installedVersionCode: Long = 1L,
    val shellAbiVersion: Int = HostAbi.SHELL_ABI_VERSION,
    val isPlayFlavor: Boolean = false,
    val activePayloadIsBuiltIn: Boolean = true,
    val pendingHotReleaseVersion: String? = null,
    val pendingHotReleaseCommit: String? = null,
    val hotRollbackNotice: String? = null,
    val shellUpgradeRequiredAbi: Int? = null,
    val availableUpdate: OtaReleaseManifest? = null,
    val majorUpdateRequired: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val downloadedApkFile: File? = null,
    val showUpdateDialog: Boolean = false,
    val updateStatusNote: String? = null,
    // Debug-build-only branch OTA switcher & version metadata (hidden in release builds)
    val isDebugBuild: Boolean = false,
    val installedBranch: String = "local",
    val installedCommitSha: String = "dev",
    val installedBuildTimeUtc: String = "",
    val debugBranchBuilds: List<DebugBranchBuild> = emptyList(),
    val isLoadingDebugBranches: Boolean = false,
    val debugBranchError: String? = null,
    val downloadingBranchName: String? = null,
    val branchDownloadProgress: Float = 0f,
    val hasPromoteToken: Boolean = false,
    val promotingBranchName: String? = null,
    val promoteStatusMessage: String? = null,
    // Feedback banner
    val statusMessage: String? = null
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = PresetRepository(application.filesDir)
    private val syntheticScene: RgbImage = CpuBurnInProcessor.generateCalibrationScene(320, 240)
    private val syntheticBitmap: Bitmap = BitmapImageAdapter.rgbImageToBitmap(syntheticScene)
    private var cachedRemotePresets: List<CameraPreset> = emptyList()
    private var hotSwapController: HotSwapController? = null

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    init {
        val cachedLive = LiveConfigSyncManager.loadCached(application.filesDir)
        cachedRemotePresets = cachedLive?.remotePresets.orEmpty()
        val loadedPresets = repo.loadAllPresets(cachedRemotePresets)
        val initial = loadedPresets.firstOrNull() ?: BuiltInPresets.all().first()
        val initialLut = repo.loadLutForPreset(initial)
        val (instCode, instName) = OtaUpdateInstaller.getInstalledVersion(application)
        _uiState.update {
            it.copy(
                presets = loadedPresets,
                activePreset = initial,
                activeLut = initialLut,
                evBias = initial.cameraSettings.defaultEvBias,
                labDraftPreset = initial,
                labDraftLut = initialLut,
                labTestImage = syntheticScene,
                labPreviewOriginal = syntheticBitmap,
                tastePreviewOriginal = syntheticBitmap,
                installedVersionCode = instCode,
                installedVersionName = instName,
                liveConfigVersion = cachedLive?.configVersion ?: 0,
                liveTuning = cachedLive?.tuning ?: LiveTuningConfig(),
                liveFeatureFlags = cachedLive?.featureFlags ?: LiveFeatureFlags(),
                liveGradeFunctionsGlslOverride = cachedLive?.gradeFunctionsGlslOverride,
                highlightProtectEnabled = cachedLive?.featureFlags?.defaultHighlightProtect ?: false,
                histogramEnabled = cachedLive?.featureFlags?.defaultHistogramEnabled ?: false,
                zebraEnabled = cachedLive?.featureFlags?.defaultZebraEnabled ?: false
            )
        }
        refreshLabPreview()
        refreshFilmRoll()
        syncLiveConfigSilently()
        checkForOtaUpdate(silent = true)
    }

    fun attachHostController(controller: HotSwapController) {
        if (hotSwapController === controller) return
        hotSwapController = controller
        val host = controller.hostInfo
        viewModelScope.launch {
            controller.activePayloadInfo.collect { info: ActivePayloadInfo ->
                _uiState.update {
                    it.copy(
                        isDebugBuild = host.isDebug,
                        isPlayFlavor = host.isPlayFlavor,
                        shellAbiVersion = host.shellAbiVersion,
                        installedVersionName = info.versionName.ifBlank { host.shellVersionName },
                        installedVersionCode = info.buildNumber.takeIf { b -> b > 0L } ?: host.shellVersionCode,
                        installedBranch = info.branch.ifBlank { host.shellBranch },
                        installedCommitSha = info.commitSha.ifBlank { host.shellCommitSha },
                        installedBuildTimeUtc = info.builtAtUtc.ifBlank { host.shellBuildTimeUtc },
                        activePayloadIsBuiltIn = info.isBuiltIn,
                        pendingHotReleaseVersion = info.pendingReleaseVersion,
                        pendingHotReleaseCommit = info.pendingReleaseCommit,
                        hotRollbackNotice = info.rollbackNotice,
                        shellUpgradeRequiredAbi = info.shellUpgradeRequiredAbi,
                        majorUpdateRequired = info.shellUpgradeRequiredAbi != null &&
                            info.shellUpgradeRequiredAbi!! > host.shellAbiVersion,
                        statusMessage = info.rollbackNotice ?: it.statusMessage
                    )
                }
            }
        }
    }

    private val screenBackStack = ArrayDeque<AppScreen>()

    fun navigate(screen: AppScreen) {
        val current = _uiState.value.currentScreen
        if (screen == current) return
        if (screen == AppScreen.CAMERA) {
            screenBackStack.clear()
        } else {
            if (screenBackStack.lastOrNull() != current) {
                screenBackStack.addLast(current)
            }
        }
        navigateInternal(screen)
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value.currentScreen
        val previous = if (screenBackStack.isNotEmpty()) {
            screenBackStack.removeLast()
        } else if (current != AppScreen.CAMERA) {
            AppScreen.CAMERA
        } else {
            return false
        }
        navigateInternal(previous)
        return true
    }

    private fun navigateInternal(screen: AppScreen) {
        if (screen == AppScreen.PRESET_LAB) {
            val active = _uiState.value.activePreset
            val lut = _uiState.value.activeLut
            _uiState.update {
                it.copy(
                    currentScreen = screen,
                    labDraftPreset = active,
                    labDraftLut = lut
                )
            }
            refreshLabPreview()
        } else if (screen == AppScreen.FILM_ROLL) {
            _uiState.update { it.copy(currentScreen = screen) }
            refreshFilmRoll()
        } else if (screen == AppScreen.DEBUG_VERSIONS && BuildConfig.DEBUG) {
            _uiState.update { it.copy(currentScreen = screen) }
            refreshDebugBranches()
        } else {
            _uiState.update { it.copy(currentScreen = screen) }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun showStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun selectPreset(preset: CameraPreset) {
        viewModelScope.launch(Dispatchers.IO) {
            val lut = repo.loadLutForPreset(preset)
            _uiState.update {
                it.copy(
                    activePreset = preset,
                    activeLut = lut,
                    evBias = preset.cameraSettings.defaultEvBias
                )
            }
        }
    }

    fun stepPreset(delta: Int) {
        val list = _uiState.value.presets
        if (list.isEmpty()) return
        val curIdx = list.indexOfFirst { it.id == _uiState.value.activePreset.id }.coerceAtLeast(0)
        val nextIdx = ((curIdx + delta) % list.size + list.size) % list.size
        selectPreset(list[nextIdx])
    }

    fun setDialMode(mode: DialMode) {
        _uiState.update { it.copy(dialMode = mode) }
    }

    fun handleDialStep(delta: Int) {
        val state = _uiState.value
        when (state.dialMode) {
            DialMode.PRESET -> stepPreset(delta)
            DialMode.EV -> {
                val next = (state.evBias + delta * 0.1f).coerceIn(-2f, 2f)
                _uiState.update { it.copy(evBias = next) }
            }
            DialMode.WARM -> {
                val cur = state.activePreset.grade.temperature
                val nextGrade = state.activePreset.grade.copy(temperature = (cur + delta * 0.05f).coerceIn(-1f, 1f))
                _uiState.update { it.copy(activePreset = it.activePreset.copy(grade = nextGrade)) }
            }
            DialMode.GRAIN -> {
                val cur = state.activePreset.grade.grainAmount
                val nextGrade = state.activePreset.grade.copy(grainAmount = (cur + delta * 0.04f).coerceIn(0f, 1f))
                _uiState.update { it.copy(activePreset = it.activePreset.copy(grade = nextGrade)) }
            }
            DialMode.LUT -> {
                val cur = state.activePreset.grade.lutStrength
                val nextGrade = state.activePreset.grade.copy(lutStrength = (cur + delta * 0.05f).coerceIn(0f, 1f))
                _uiState.update { it.copy(activePreset = it.activePreset.copy(grade = nextGrade)) }
            }
            DialMode.ZOOM -> {
                val next = (state.zoomRatio + delta * 0.2f).coerceIn(state.minZoom, state.maxZoom)
                _uiState.update { it.copy(zoomRatio = next) }
            }
        }
    }

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val cur = _uiState.value.activePreset.cameraSettings.aspectRatio
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        _uiState.update {
            it.copy(
                activePreset = it.activePreset.copy(
                    cameraSettings = it.activePreset.cameraSettings.copy(aspectRatio = next)
                )
            )
        }
    }

    fun cycleFlashMode() {
        val modes = FlashModeOption.entries
        val cur = _uiState.value.flashMode
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        _uiState.update { it.copy(flashMode = next) }
    }

    fun cycleGridMode() {
        val modes = GridMode.entries
        val cur = _uiState.value.gridMode
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        _uiState.update { it.copy(gridMode = next) }
    }

    fun cycleTimer() {
        val next = when (_uiState.value.timerSeconds) {
            0 -> 3
            3 -> 10
            else -> 0
        }
        _uiState.update { it.copy(timerSeconds = next) }
    }

    fun toggleSound() {
        _uiState.update { it.copy(soundEnabled = !it.soundEnabled) }
    }

    fun toggleSplitCompare() {
        _uiState.update { it.copy(splitCompareEnabled = !it.splitCompareEnabled) }
    }

    fun setSplitPosition(pos: Float) {
        _uiState.update { it.copy(splitComparePosition = pos.coerceIn(0.08f, 0.92f)) }
    }

    fun setZoomRatio(zoom: Float) {
        val st = _uiState.value
        _uiState.update { it.copy(zoomRatio = zoom.coerceIn(st.minZoom, st.maxZoom)) }
    }

    fun toggleHighlightProtect() {
        _uiState.update { it.copy(highlightProtectEnabled = !it.highlightProtectEnabled) }
    }

    fun toggleAeAwbLock() {
        _uiState.update { it.copy(aeAwbLocked = !it.aeAwbLocked) }
    }

    fun cyclePreProcessingMode() {
        val modes = com.veryinterestingcam.app.model.PreProcessingMode.entries
        val cur = _uiState.value.preProcessingMode
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        _uiState.update { it.copy(preProcessingMode = next) }
    }

    fun toggleRawDng() {
        _uiState.update { it.copy(rawDngEnabled = !it.rawDngEnabled) }
    }

    fun toggleCleanMaster() {
        _uiState.update { it.copy(saveCleanMaster = !it.saveCleanMaster) }
    }

    fun toggleHistogram() {
        _uiState.update { it.copy(histogramEnabled = !it.histogramEnabled) }
    }

    fun toggleZebra() {
        _uiState.update { it.copy(zebraEnabled = !it.zebraEnabled) }
    }

    fun updateLightTelemetry(telemetry: LightMeterTelemetry) {
        _uiState.update { it.copy(lightTelemetry = telemetry) }
    }

    fun updateCameraCapabilities(
        minZoom: Float,
        maxZoom: Float,
        hasFlash: Boolean,
        supportsHardwareEv: Boolean,
        supportsRawDng: Boolean
    ) {
        _uiState.update {
            it.copy(
                minZoom = minZoom,
                maxZoom = maxZoom.coerceAtLeast(minZoom),
                hasFlash = hasFlash,
                supportsHardwareEv = supportsHardwareEv,
                supportsRawDng = supportsRawDng,
                zoomRatio = it.zoomRatio.coerceIn(minZoom, maxZoom.coerceAtLeast(minZoom))
            )
        }
    }

    fun setFrontCameraFlag(isFront: Boolean) {
        _uiState.update { it.copy(isFrontCamera = isFront) }
    }

    fun triggerShutterWithTimer(onFire: () -> Unit) {
        val seconds = _uiState.value.timerSeconds
        if (seconds <= 0) {
            onFire()
            return
        }
        viewModelScope.launch {
            for (rem in seconds downTo 1) {
                _uiState.update { it.copy(countdownRemaining = rem) }
                delay(1000L)
            }
            _uiState.update { it.copy(countdownRemaining = 0) }
            onFire()
        }
    }

    fun processAndSaveCapture(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        mirrored: Boolean,
        dngBytes: ByteArray? = null
    ) {
        val state = _uiState.value
        val preset = state.activePreset
        val lut = state.activeLut
        val digitalEvFallback = if (state.supportsHardwareEv) 0f else state.evBias
        val highlightProtect = state.highlightProtectEnabled
        val saveMaster = state.saveCleanMaster
        val ispLabel = state.preProcessingMode.label

        viewModelScope.launch {
            _uiState.update { it.copy(shutterPulse = true, isBurningCapture = true) }
            delay(90L)
            _uiState.update { it.copy(shutterPulse = false) }

            try {
                val (saved, thumb, savedDng) = withContext(Dispatchers.Default) {
                    val now = System.currentTimeMillis()
                    val app = getApplication<Application>()
                    val opticalExif = BitmapImageAdapter.extractOpticalExif(jpegBytes)
                    val note = "ISP:$ispLabel HL:${if (highlightProtect) "ON" else "OFF"}"
                    val upright = BitmapImageAdapter.decodeCapturedJpeg(jpegBytes, rotationDegrees, mirrored)
                    if (saveMaster) {
                        MediaStoreRepository.saveCleanMasterJpeg(
                            context = app,
                            bitmap = upright,
                            dateTakenMs = now,
                            opticalExif = opticalExif
                        )
                    }
                    val dngName = if (dngBytes != null) {
                        MediaStoreRepository.saveRawDng(app, dngBytes, preset.name, dateTakenMs = now)
                    } else null

                    val burned = ImageBurnInProcessor.burnIn(
                        sourceBitmap = upright,
                        preset = preset,
                        lut3D = lut,
                        digitalEvFallback = digitalEvFallback,
                        highlightProtect = highlightProtect,
                        timestampMs = now,
                        gradeFunctionsGlslOverride = state.liveGradeFunctionsGlslOverride
                    )
                    if (burned !== upright) upright.recycle()

                    val savedItem = MediaStoreRepository.saveBurnedInJpeg(
                        context = app,
                        bitmap = burned,
                        presetName = preset.name,
                        dateTakenMs = now,
                        opticalExif = opticalExif,
                        processingNote = note
                    )
                    val previewThumb = Bitmap.createScaledBitmap(burned, 140, 140, true)
                    burned.recycle()
                    Triple(savedItem, previewThumb, dngName)
                }
                val suffix = when {
                    savedDng != null -> " + DNG"
                    saveMaster -> " + MASTER"
                    else -> ""
                }
                _uiState.update {
                    it.copy(
                        isBurningCapture = false,
                        lastShotThumbnail = thumb,
                        recentShots = listOf(saved) + it.recentShots,
                        statusMessage = "Burned in ${preset.name}$suffix → DCIM/VeryInterestingCam"
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBurningCapture = false,
                        statusMessage = "Save error: ${t.message ?: "could not burn image"}"
                    )
                }
            }
        }
    }

    fun refreshFilmRoll() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val shots = MediaStoreRepository.loadRecentShots(app, limit = 60)
            val firstThumb = shots.firstOrNull()?.let {
                BitmapImageAdapter.decodeThumbnailFromUri(app, Uri.parse(it.contentUri), maxDimension = 180)
            }
            _uiState.update {
                it.copy(recentShots = shots, lastShotThumbnail = firstThumb ?: it.lastShotThumbnail)
            }
        }
    }

    fun deleteShot(item: CapturedPhotoItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = MediaStoreRepository.deleteShot(getApplication(), item.contentUri)
            if (ok) {
                refreshFilmRoll()
                _uiState.update { it.copy(statusMessage = "Deleted ${item.displayName}") }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Taste Matcher (Multi-photo 1–5 & Before/After LUT Calibration)
    // -----------------------------------------------------------------------------------------

    fun setTasteMode(mode: TasteMode) {
        _uiState.update { it.copy(tasteMode = mode) }
    }

    fun setTastePresetName(name: String) {
        _uiState.update { it.copy(tastePresetName = name) }
    }

    fun setLutPresetName(name: String) {
        _uiState.update { it.copy(lutPresetName = name) }
    }

    fun onTastePhotosPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val limited = uris.take(5)
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val thumbs = limited.mapNotNull { BitmapImageAdapter.decodeThumbnailFromUri(app, it, 220) }
            _uiState.update {
                it.copy(
                    selectedTasteUris = limited,
                    tasteThumbnails = thumbs,
                    tasteResult = null,
                    tastePreviewGraded = null
                )
            }
        }
    }

    fun clearTastePhotos() {
        _uiState.update {
            it.copy(
                selectedTasteUris = emptyList(),
                tasteThumbnails = emptyList(),
                tasteResult = null,
                tastePreviewGraded = null
            )
        }
    }

    fun analyzeTasteProfile() {
        val uris = _uiState.value.selectedTasteUris
        if (uris.isEmpty()) {
            showStatus("Pick 1–5 edited photos from your gallery first")
            return
        }
        val name = _uiState.value.tastePresetName
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingTaste = true) }
            try {
                val (result, gradedPreview) = withContext(Dispatchers.Default) {
                    val app = getApplication<Application>()
                    val images = uris.map { BitmapImageAdapter.decodeRgbImageFromUri(app, it, maxDimension = 256) }
                    val res = MultiPhotoTasteExtractor.analyze(images, presetName = name, generateLut = false)
                    val previewRgb = CpuBurnInProcessor.process(syntheticScene, res.preset.grade)
                    res to BitmapImageAdapter.rgbImageToBitmap(previewRgb)
                }
                _uiState.update {
                    it.copy(
                        isAnalyzingTaste = false,
                        tasteResult = result,
                        tastePreviewOriginal = syntheticBitmap,
                        tastePreviewGraded = gradedPreview
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isAnalyzingTaste = false,
                        statusMessage = "Taste analysis failed: ${t.message}"
                    )
                }
            }
        }
    }

    fun saveAndActivateTastePreset() {
        val result = _uiState.value.tasteResult ?: return
        val name = _uiState.value.tastePresetName.trim().ifEmpty { result.preset.name }.uppercase()
        viewModelScope.launch(Dispatchers.IO) {
            val saved = repo.saveCustomPreset(result.preset.copy(name = name), null)
            val all = repo.loadAllPresets(cachedRemotePresets)
            _uiState.update {
                it.copy(
                    presets = all,
                    activePreset = saved,
                    activeLut = null,
                    evBias = saved.cameraSettings.defaultEvBias,
                    currentScreen = AppScreen.CAMERA,
                    statusMessage = "Loaded taste preset ${saved.name} into live camera"
                )
            }
        }
    }

    fun onBeforePhotoPicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val thumb = BitmapImageAdapter.decodeThumbnailFromUri(getApplication(), uri, 320)
            _uiState.update {
                it.copy(
                    beforeUri = uri,
                    beforeThumb = thumb,
                    lutCalibrationResult = null,
                    lutMatchedPreview = null
                )
            }
        }
    }

    fun onAfterPhotoPicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val thumb = BitmapImageAdapter.decodeThumbnailFromUri(getApplication(), uri, 320)
            _uiState.update {
                it.copy(
                    afterUri = uri,
                    afterThumb = thumb,
                    lutCalibrationResult = null,
                    lutMatchedPreview = null
                )
            }
        }
    }

    fun calibrateBeforeAfterLut() {
        val beforeUri = _uiState.value.beforeUri
        val afterUri = _uiState.value.afterUri
        if (beforeUri == null || afterUri == null) {
            showStatus("Pick both BEFORE (original) and AFTER (your edit) photos")
            return
        }
        val name = _uiState.value.lutPresetName
        viewModelScope.launch {
            _uiState.update { it.copy(isCalibratingLut = true) }
            try {
                val (res, matchedBmp) = withContext(Dispatchers.Default) {
                    val app = getApplication<Application>()
                    val bImg = BitmapImageAdapter.decodeRgbImageFromUri(app, beforeUri, maxDimension = 256)
                    val aImg = BitmapImageAdapter.decodeRgbImageFromUri(app, afterUri, maxDimension = 256)
                    val cal = BeforeAfterLutCalibrator.calibrate(bImg, aImg, presetName = name, lutSize = 17)
                    val lut = Lut3D(cal.lutSize, cal.lut3DData, cal.preset.name)
                    val previewRgb = CpuBurnInProcessor.process(bImg, cal.preset.grade, lut3D = lut)
                    cal to BitmapImageAdapter.rgbImageToBitmap(previewRgb)
                }
                _uiState.update {
                    it.copy(
                        isCalibratingLut = false,
                        lutCalibrationResult = res,
                        lutMatchedPreview = matchedBmp
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCalibratingLut = false,
                        statusMessage = "LUT calibration failed: ${t.message}"
                    )
                }
            }
        }
    }

    fun saveAndActivateCalibratedLut() {
        val res = _uiState.value.lutCalibrationResult ?: return
        val name = _uiState.value.lutPresetName.trim().ifEmpty { res.preset.name }.uppercase()
        viewModelScope.launch(Dispatchers.IO) {
            val lut = Lut3D(res.lutSize, res.lut3DData, name)
            val saved = repo.saveCustomPreset(res.preset.copy(name = name), lut)
            val all = repo.loadAllPresets(cachedRemotePresets)
            _uiState.update {
                it.copy(
                    presets = all,
                    activePreset = saved,
                    activeLut = lut,
                    evBias = saved.cameraSettings.defaultEvBias,
                    currentScreen = AppScreen.CAMERA,
                    statusMessage = "Calibrated ${saved.name} (${String.format("%.1f", res.psnrDb)} dB) active"
                )
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Preset Lab
    // -----------------------------------------------------------------------------------------

    fun selectLabPreset(preset: CameraPreset) {
        viewModelScope.launch(Dispatchers.IO) {
            val lut = repo.loadLutForPreset(preset)
            _uiState.update { it.copy(labDraftPreset = preset, labDraftLut = lut) }
            refreshLabPreview()
        }
    }

    fun updateLabGrade(transform: (ColorGradeParams) -> ColorGradeParams) {
        _uiState.update {
            it.copy(labDraftPreset = it.labDraftPreset.copy(grade = transform(it.labDraftPreset.grade).normalized()))
        }
        refreshLabPreview()
    }

    fun updateLabAspect(ratio: AspectRatioMode) {
        _uiState.update {
            it.copy(
                labDraftPreset = it.labDraftPreset.copy(
                    cameraSettings = it.labDraftPreset.cameraSettings.copy(aspectRatio = ratio)
                )
            )
        }
    }

    fun updateLabFrame(frame: FrameStyle) {
        _uiState.update {
            it.copy(
                labDraftPreset = it.labDraftPreset.copy(
                    cameraSettings = it.labDraftPreset.cameraSettings.copy(frameStyle = frame)
                )
            )
        }
    }

    fun updateLabDateStamp(enabled: Boolean) {
        _uiState.update {
            it.copy(
                labDraftPreset = it.labDraftPreset.copy(
                    cameraSettings = it.labDraftPreset.cameraSettings.copy(burnDateStamp = enabled)
                )
            )
        }
    }

    fun updateLabDefaultEv(ev: Float) {
        _uiState.update {
            it.copy(
                labDraftPreset = it.labDraftPreset.copy(
                    cameraSettings = it.labDraftPreset.cameraSettings.copy(defaultEvBias = ev.coerceIn(-2f, 2f))
                )
            )
        }
    }

    fun updateLabName(name: String) {
        _uiState.update { it.copy(labDraftPreset = it.labDraftPreset.copy(name = name)) }
    }

    fun onLabTestPhotoPicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rgb = BitmapImageAdapter.decodeRgbImageFromUri(getApplication(), uri, maxDimension = 360)
                val bmp = BitmapImageAdapter.rgbImageToBitmap(rgb)
                _uiState.update { it.copy(labTestImage = rgb, labPreviewOriginal = bmp) }
                refreshLabPreview()
            } catch (_: Throwable) {
            }
        }
    }

    fun duplicateCurrentLabPreset() {
        viewModelScope.launch(Dispatchers.IO) {
            val dup = repo.duplicatePreset(_uiState.value.labDraftPreset)
            val all = repo.loadAllPresets(cachedRemotePresets)
            val lut = repo.loadLutForPreset(dup)
            _uiState.update {
                it.copy(
                    presets = all,
                    labDraftPreset = dup,
                    labDraftLut = lut,
                    statusMessage = "Duplicated as ${dup.name}"
                )
            }
        }
    }

    fun deleteCurrentLabPreset() {
        val draft = _uiState.value.labDraftPreset
        if (draft.source == PresetSource.BUILT_IN) {
            showStatus("Factory presets can be duplicated or edited, not deleted")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteCustomPreset(draft.id)
            val all = repo.loadAllPresets(cachedRemotePresets)
            val fallback = all.first()
            val fallbackLut = repo.loadLutForPreset(fallback)
            _uiState.update {
                it.copy(
                    presets = all,
                    activePreset = fallback,
                    activeLut = fallbackLut,
                    labDraftPreset = fallback,
                    labDraftLut = fallbackLut,
                    statusMessage = "Deleted ${draft.name}"
                )
            }
            refreshLabPreview()
        }
    }

    fun applyAndSaveLabPreset() {
        val draft = _uiState.value.labDraftPreset
        val lut = _uiState.value.labDraftLut
        viewModelScope.launch(Dispatchers.IO) {
            val toSave = if (draft.source == PresetSource.BUILT_IN) {
                val newId = "custom_${UUID.randomUUID().toString().take(8)}"
                draft.copy(
                    id = newId,
                    name = "${draft.name} MOD",
                    source = PresetSource.CUSTOM,
                    createdAtEpochMs = System.currentTimeMillis()
                )
            } else {
                draft
            }
            val saved = repo.saveCustomPreset(toSave, lut)
            val all = repo.loadAllPresets(cachedRemotePresets)
            _uiState.update {
                it.copy(
                    presets = all,
                    activePreset = saved,
                    activeLut = lut,
                    evBias = saved.cameraSettings.defaultEvBias,
                    currentScreen = AppScreen.CAMERA,
                    statusMessage = "Saved & armed ${saved.name}"
                )
            }
        }
    }

    fun exportLabPresetCubeString(): Pair<String, String> {
        val draft = _uiState.value.labDraftPreset
        val cubeText = repo.exportPresetCubeString(draft, size = 17)
        val safeName = draft.name.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "PRESET" }
        return "$safeName.cube" to cubeText
    }

    fun importCubeFromText(cubeText: String, displayName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val saved = repo.importCubePreset(cubeText, displayName)
                val lut = repo.loadLutForPreset(saved)
                val all = repo.loadAllPresets(cachedRemotePresets)
                _uiState.update {
                    it.copy(
                        presets = all,
                        labDraftPreset = saved,
                        labDraftLut = lut,
                        statusMessage = "Imported ${saved.name} (.cube)"
                    )
                }
                refreshLabPreview()
            } catch (t: Throwable) {
                showStatus("Import failed: ${t.message}")
            }
        }
    }

    private fun refreshLabPreview() {
        val src = _uiState.value.labTestImage ?: syntheticScene
        val draft = _uiState.value.labDraftPreset
        val lut = _uiState.value.labDraftLut
        viewModelScope.launch(Dispatchers.Default) {
            val out = CpuBurnInProcessor.process(src, draft.grade, lut3D = lut)
            val bmp = BitmapImageAdapter.rgbImageToBitmap(out)
            _uiState.update { it.copy(labPreviewGraded = bmp) }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Silent Live Config Sync & Major Native APK Updates
    // -----------------------------------------------------------------------------------------

    private fun syncLiveConfigSilently() {
        viewModelScope.launch {
            val bundle: LiveConfigBundle = withContext(Dispatchers.IO) {
                LiveConfigSyncManager.fetchAndCache(getApplication<Application>().filesDir)
            } ?: return@launch

            cachedRemotePresets = bundle.remotePresets
            val reloaded = withContext(Dispatchers.IO) {
                repo.loadAllPresets(cachedRemotePresets)
            }
            val currentActiveId = _uiState.value.activePreset.id
            val updatedActive = reloaded.firstOrNull { it.id == currentActiveId } ?: _uiState.value.activePreset
            val updatedLut = if (updatedActive !== _uiState.value.activePreset) {
                withContext(Dispatchers.IO) { repo.loadLutForPreset(updatedActive) }
            } else {
                _uiState.value.activeLut
            }

            _uiState.update {
                it.copy(
                    presets = reloaded,
                    activePreset = updatedActive,
                    activeLut = updatedLut,
                    liveConfigVersion = bundle.configVersion,
                    liveTuning = bundle.tuning,
                    liveFeatureFlags = bundle.featureFlags,
                    liveGradeFunctionsGlslOverride = bundle.gradeFunctionsGlslOverride
                )
            }
            refreshLabPreview()
        }
    }

    private fun isDebugHost(): Boolean =
        hotSwapController?.hostInfo?.isDebug ?: _uiState.value.isDebugBuild

    fun openUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = true) }
        if (!_uiState.value.isDownloadingUpdate && !_uiState.value.isCheckingUpdate) {
            syncLiveConfigSilently()
            checkForHotReleaseUpdate(silent = false)
            checkForOtaUpdate(silent = false)
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun setUpdateStatusNote(note: String) {
        _uiState.update { it.copy(updateStatusNote = note) }
    }

    fun clearHotRollbackNotice() {
        hotSwapController?.clearRollbackNotice()
        _uiState.update { it.copy(hotRollbackNotice = null) }
    }

    fun checkForHotReleaseUpdate(silent: Boolean = false) {
        val controller = hotSwapController ?: return
        if (controller.hostInfo.isPlayFlavor) return
        if (!silent) {
            _uiState.update { it.copy(updateStatusNote = "Checking hot-swap OTA feed...") }
        }
        controller.checkAndStageReleaseHotUpdate { updatedOrStaged, message ->
            _uiState.update {
                it.copy(
                    updateStatusNote = if (updatedOrStaged || !silent) message else it.updateStatusNote,
                    statusMessage = if (updatedOrStaged && !silent) message else it.statusMessage
                )
            }
        }
    }

    fun applyPendingHotRelease() {
        val controller = hotSwapController ?: return
        val swapped = controller.applyPendingReleaseNow()
        if (swapped) {
            _uiState.update { it.copy(showUpdateDialog = false, statusMessage = "Applying hot-swap update...") }
        } else {
            _uiState.update { it.copy(updateStatusNote = "No staged hot-swap bundle ready yet") }
        }
    }

    fun resetToBuiltInPayload() {
        val controller = hotSwapController ?: return
        controller.resetToBuiltInPayload()
        _uiState.update { it.copy(statusMessage = "Resetting to built-in payload...") }
    }

    fun triggerSilentShellUpdate() {
        val controller = hotSwapController ?: return
        val manifest = _uiState.value.availableUpdate ?: return
        if (!controller.canInstallPackages()) {
            _uiState.update {
                it.copy(updateStatusNote = "Allow 'Install unknown apps' once for zero-tap shell updates.")
            }
            controller.openUnknownSourcesSettings()
            return
        }
        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadProgress = 0f,
                updateStatusNote = "Downloading Shell v${manifest.versionName} (silent update)..."
            )
        }
        controller.triggerSilentShellUpdate(
            apkUrl = manifest.apkUrl,
            sha256 = manifest.sha256,
            sizeBytes = manifest.sizeBytes,
            versionName = manifest.versionName,
            versionCode = manifest.versionCode,
            onProgress = { progress ->
                _uiState.update { it.copy(updateDownloadProgress = progress) }
            },
            onResult = { success, message ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateDownloadProgress = if (success) 1f else 0f,
                        updateStatusNote = message,
                        statusMessage = message
                    )
                }
            }
        )
    }

    fun checkForOtaUpdate(silent: Boolean = false) {
        if (_uiState.value.isCheckingUpdate || _uiState.value.isDownloadingUpdate) return
        val installedCode = hotSwapController?.hostInfo?.shellVersionCode ?: _uiState.value.installedVersionCode
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isCheckingUpdate = true, updateStatusNote = "Checking GitHub update feed...") }
            } else {
                _uiState.update { it.copy(isCheckingUpdate = true) }
            }
            val result = withContext(Dispatchers.IO) {
                OtaUpdateManager.checkForUpdate(installedCode)
            }
            when (result) {
                is OtaCheckResult.UpdateAvailable -> {
                    val m = result.manifest
                    val needsShellAbi = (_uiState.value.shellUpgradeRequiredAbi ?: 0) > _uiState.value.shellAbiVersion
                    val isMajor = needsShellAbi || OtaUpdateManager.isMajorUpdate(installedCode, m)
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = m,
                            majorUpdateRequired = isMajor,
                            updateStatusNote = if (needsShellAbi) {
                                "Shell ABI update required (zero-tap PackageInstaller ready)"
                            } else if (isMajor) {
                                "Major native shell update ready (SHA-256 verified)"
                            } else {
                                "Hot-swap OTA delivers updates in-app with no reinstall"
                            }
                        )
                    }
                }
                is OtaCheckResult.UpToDate -> {
                    val m = result.manifest
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = null,
                            majorUpdateRequired = (_uiState.value.shellUpgradeRequiredAbi ?: 0) > _uiState.value.shellAbiVersion,
                            downloadedApkFile = null,
                            updateStatusNote = if (silent) it.updateStatusNote else "Up to date (v${m.versionName} · b${m.versionCode})"
                        )
                    }
                }
                is OtaCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateStatusNote = if (silent) it.updateStatusNote else result.message
                        )
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Debug-Build-Only Branch Hot-Swap Switcher (hidden & no-op in release builds)
    // -----------------------------------------------------------------------------------------

    fun refreshDebugBranches() {
        if (!isDebugHost() || _uiState.value.isLoadingDebugBranches) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val token = withContext(Dispatchers.IO) { DebugTokenStore.loadToken(app) }
            _uiState.update {
                it.copy(
                    isLoadingDebugBranches = true,
                    debugBranchError = null,
                    hasPromoteToken = !token.isNullOrBlank()
                )
            }
            val result = withContext(Dispatchers.IO) {
                DebugBranchOtaManager.fetchAvailableBranchBuilds(authToken = token)
            }
            result.fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            isLoadingDebugBranches = false,
                            debugBranchBuilds = list,
                            debugBranchError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDebugBranches = false,
                            debugBranchError = err.message ?: "Failed to load GitHub branches"
                        )
                    }
                }
            )
        }
    }

    fun savePromoteToken(rawToken: String) {
        if (!isDebugHost()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DebugTokenStore.saveToken(app, rawToken)
            }
            val hasToken = withContext(Dispatchers.IO) { DebugTokenStore.hasToken(app) }
            _uiState.update {
                it.copy(
                    hasPromoteToken = hasToken,
                    promoteStatusMessage = if (hasToken) "GitHub token saved (AndroidKeyStore encrypted)" else "GitHub token cleared",
                    debugBranchError = null
                )
            }
            refreshDebugBranches()
        }
    }

    fun clearPromoteToken() {
        if (!isDebugHost()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DebugTokenStore.clearToken(app)
            }
            _uiState.update {
                it.copy(
                    hasPromoteToken = false,
                    promoteStatusMessage = "GitHub token cleared",
                    debugBranchError = null
                )
            }
        }
    }

    fun promoteOrRejectQueueHead(build: DebugBranchBuild, action: PromoteAction) {
        if (!isDebugHost()) return
        if (_uiState.value.promotingBranchName != null) return
        val cur = _uiState.value
        val expectedSha = build.manifest?.commitSha?.takeIf { it.isNotBlank() } ?: build.headSha

        if (action == PromoteAction.APPROVE &&
            !DebugBranchOtaManager.canApprove(build, cur.installedBranch, cur.installedCommitSha)
        ) {
            _uiState.update {
                it.copy(debugBranchError = "Cannot approve: must be #1 in FIFO queue, conflict-free, and running commit $expectedSha")
            }
            return
        }
        if (action == PromoteAction.REJECT && !DebugBranchOtaManager.canReject(build)) {
            _uiState.update {
                it.copy(debugBranchError = "Only the #1 branch in the FIFO queue can be rejected/archived")
            }
            return
        }

        val app = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    promotingBranchName = build.branch,
                    debugBranchError = null,
                    promoteStatusMessage = null
                )
            }
            val token = withContext(Dispatchers.IO) { DebugTokenStore.loadToken(app) }.orEmpty()
            val result = withContext(Dispatchers.IO) {
                DebugBranchOtaManager.dispatchPromoteWorkflow(
                    action = action,
                    branch = build.branch,
                    expectedHeadSha = expectedSha,
                    authToken = token
                )
            }
            result.fold(
                onSuccess = {
                    val verb = if (action == PromoteAction.APPROVE) "Promotion" else "Archive/reject"
                    _uiState.update {
                        it.copy(
                            promotingBranchName = null,
                            promoteStatusMessage = "$verb dispatched for ${build.branch} ($expectedSha). Refresh in ~30s to see queue update."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            promotingBranchName = null,
                            debugBranchError = err.message ?: "Failed to dispatch promote workflow"
                        )
                    }
                }
            )
        }
    }

    fun hotSwapToDebugBranch(build: DebugBranchBuild) {
        if (!isDebugHost()) return
        val controller = hotSwapController ?: return
        val hotJson = build.hotManifestJson
        if (hotJson.isNullOrBlank()) {
            _uiState.update {
                it.copy(debugBranchError = "Branch ${build.branch} does not have a signed hot-swap .dex bundle yet")
            }
            return
        }
        if (_uiState.value.downloadingBranchName != null) return

        _uiState.update {
            it.copy(
                downloadingBranchName = build.branch,
                branchDownloadProgress = 0f,
                debugBranchError = null,
                promoteStatusMessage = null
            )
        }
        controller.hotSwapToDebugBranch(
            branch = build.branch,
            manifestJson = hotJson,
            onProgress = { progress ->
                _uiState.update { it.copy(branchDownloadProgress = progress) }
            },
            onResult = { success, message ->
                _uiState.update {
                    it.copy(
                        downloadingBranchName = null,
                        branchDownloadProgress = if (success) 1f else 0f,
                        debugBranchError = if (success) null else message,
                        promoteStatusMessage = if (success) message else null,
                        statusMessage = message
                    )
                }
            }
        )
    }
}
