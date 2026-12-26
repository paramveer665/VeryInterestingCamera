---
name: vicam-architecture
description: Complete knowledge architecture map of VeryInteresting Camera — package layout, Where-to-Edit routing table, camera/shader/color/update pipelines, test suites, and offline verification commands. Use before modifying code so you jump directly to the right files without scanning the whole repo.
---

# VeryInteresting Camera — Codebase Knowledge Architecture

## Quick Facts
- **Package / App ID**: `com.veryinterestingcam.app`
- **Stack**: Kotlin `2.0.21`, Jetpack Compose (BOM `2024.10.01`), Material 3, CameraX `1.4.0`, Camera2 Interop, OpenGL ES `3.0` (`#version 300 es`)
- **SDK**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, `AGP = 8.5.2`, `Gradle = 8.8`, `JVM = 17`
- **Versioning**: `app/build.gradle.kts` (`APP_VERSION_NAME` / `APP_VERSION_CODE` env vars; fallback `"1.0.0"` / `1`)

## "Where to Edit" Routing Table

| If you need to change… | Go directly to… |
| :--- | :--- |
| App version / SDK / deps / signing | `app/build.gradle.kts`, `gradle/libs.versions.toml` |
| App entry point, permissions, `BackHandler`, OTA/Live-Sync dialog | `app/src/main/java/com/veryinterestingcam/app/MainActivity.kt` |
| Global UI state, navigation back stack, dial actions, capture flow, live sync | `app/src/main/java/com/veryinterestingcam/app/ui/CameraViewModel.kt` |
| Main camera viewfinder, optics rail, dial deck, shutter button | `app/src/main/java/com/veryinterestingcam/app/ui/screens/CameraScreen.kt` |
| Film roll grid, full-screen viewer, share/delete | `app/src/main/java/com/veryinterestingcam/app/ui/screens/FilmRollScreen.kt` |
| Preset Lab editor, 5 tabs, `.cube` import/export | `app/src/main/java/com/veryinterestingcam/app/ui/screens/PresetLabScreen.kt` |
| Taste Matcher (1–5 photos) & Before/After 17³ LUT UI | `app/src/main/java/com/veryinterestingcam/app/ui/screens/TasteMatcherScreen.kt` |
| `KnurledDialWheel`, `HardwareSlider`, keycaps, swatches, haptics | `app/src/main/java/com/veryinterestingcam/app/ui/components/HardwareControls.kt` |
| Grid overlays, focus reticle, histogram overlay, split curtain | `app/src/main/java/com/veryinterestingcam/app/ui/components/ViewfinderOverlay.kt` |
| Colors, typography, hardware theme palette (`ViColors`) | `app/src/main/java/com/veryinterestingcam/app/ui/theme/Theme.kt` |
| CameraX binding, EV/zoom/flash/AE-AWB lock, ISP modes, `ImageAnalysis` | `app/src/main/java/com/veryinterestingcam/app/camera/CameraController.kt` |
| Camera2 `RAW_SENSOR` `.dng` capture helper | `app/src/main/java/com/veryinterestingcam/app/camera/Camera2RawCaptureHelper.kt` |
| GLSL ES 3.0 shaders (live viewfinder + still burn-in + zebras) | `app/src/main/java/com/veryinterestingcam/app/gl/ShaderSources.kt` |
| Live viewfinder OpenGL ES renderer | `app/src/main/java/com/veryinterestingcam/app/gl/CameraGlRenderer.kt` |
| Still photo GPU burn-in + frame + date stamp | `app/src/main/java/com/veryinterestingcam/app/gl/ImageBurnInProcessor.kt` |
| CPU fallback grading, calibration scene, TPDF dither | `app/src/main/java/com/veryinterestingcam/app/color/CpuBurnInProcessor.kt` |
| OKLab / linear sRGB / HSL / skin mask conversions | `app/src/main/java/com/veryinterestingcam/app/color/ColorSpaces.kt` |
| Tone curve evaluation & highlight roll-off | `app/src/main/java/com/veryinterestingcam/app/color/ToneCurveEvaluator.kt` |
| 3D LUT data structure & `.cube` parser/exporter | `app/src/main/java/com/veryinterestingcam/app/color/Lut3D.kt`, `Lut3DGenerator.kt` |
| 1–5 photo taste extraction | `app/src/main/java/com/veryinterestingcam/app/color/MultiPhotoTasteExtractor.kt` |
| Before/After 17³ LUT ridge/Jacobi calibrator | `app/src/main/java/com/veryinterestingcam/app/color/BeforeAfterLutCalibrator.kt` |
| Real-time RGB/Luma histogram, CCT, clip/crush, advisories | `app/src/main/java/com/veryinterestingcam/app/color/LightMeterAnalyzer.kt` |
| RAW highlight reconstruction & shadow chroma denoise | `app/src/main/java/com/veryinterestingcam/app/color/LinearLightPreprocessor.kt` |
| Bitmap decoding, rotation/mirroring, optical EXIF preservation | `app/src/main/java/com/veryinterestingcam/app/imaging/BitmapImageAdapter.kt` |
| Preset data models (`CameraPreset`, `ColorGradeParams`, etc.) | `app/src/main/java/com/veryinterestingcam/app/model/PresetModels.kt` |
| 8 built-in factory presets | `app/src/main/java/com/veryinterestingcam/app/model/BuiltInPresets.kt` |
| Preset JSON codec & local/remote preset merge | `app/src/main/java/com/veryinterestingcam/app/data/PresetJsonCodec.kt`, `PresetRepository.kt` |
| Saving/loading JPEGs & DNGs in `DCIM/VeryInterestingCam` | `app/src/main/java/com/veryinterestingcam/app/data/MediaStoreRepository.kt` |
| Procedural click/detent audio & vibration haptics | `app/src/main/java/com/veryinterestingcam/app/audio/TactileSoundSynthesizer.kt`, `TactileFeedbackEngine.kt` |
| Silent live config sync (`assets/live/config.json`) | `app/src/main/java/com/veryinterestingcam/app/update/LiveConfigSyncManager.kt`, `assets/live/config.json` |
| Major APK OTA checker, SHA-256 verifier & `FileProvider` installer | `app/src/main/java/com/veryinterestingcam/app/update/OtaUpdateManager.kt`, `OtaUpdateInstaller.kt`, `app/src/main/res/xml/file_paths.xml` |
| Debug-only branch OTA discovery & Version/Branch switcher UI | `app/src/main/java/com/veryinterestingcam/app/update/DebugBranchOtaManager.kt`, `app/src/main/java/com/veryinterestingcam/app/ui/screens/DebugVersionScreen.kt`, `app/src/debug/res/values/strings.xml` |
| Android Manifest, themes, strings, API 27+ attrs | `app/src/main/AndroidManifest.xml`, `app/src/main/res/values*/` |
| CI/CD, OTA publishing, live config bump, release workflow | `.github/workflows/android-ci.yml`, `.github/workflows/android-release.yml` |
| Engineering backlog / completed optical tickets | `TICKETS.md` |

## Runtime Pipelines
1. **Live Viewfinder**: `CameraController` → `SurfaceTexture` → `CameraGlRenderer` (`CAMERA_FRAGMENT_SHADER` with live-only zebras + split curtain) + `ImageAnalysis` (`RGBA_8888`, ~6 Hz) → `LightMeterAnalyzer` → `LiveHistogramOverlay`.
2. **Still Capture & Burn-In**: `CameraController` (JPEG + optional `RAW_SENSOR` DNG) → `CameraViewModel.processAndSaveCapture` → `BitmapImageAdapter` (EXIF + upright decode) → optional `MASTER` JPEG / `.dng` → `ImageBurnInProcessor` (`STILL_FRAGMENT_SHADER`, no zebras) → `MediaStoreRepository` (`DCIM/VeryInterestingCam`).
3. **Three-Tier Updates**:
   - **Tier 1 (Silent Live Sync)**: `assets/live/config.json` → `LiveConfigSyncManager.fetchAndCache` → merges `remotePresets`, `tuning`, `featureFlags`, optional shader override silently in background.
   - **Tier 2 (Major Native Release OTA)**: `assets/releases/latest.json` on default branch (`feat/very-interesting-camera`) → `OtaUpdateManager.isMajorUpdate` → `OTA!` badge only when `majorNativeUpdate == true` or `minNativeVersionCode > installedVersionCode`.
   - **Tier 3 (Debug Branch OTA — No Merge Needed)**: Every branch push publishes `assets/debug/latest.json` + `assets/debug/VeryInterestingCamera-debug.apk`. The **VI·Cam Debug** app (`com.veryinterestingcam.app.debug`, installs side-by-side with release) discovers all `bug/*` & `feat/*` branches via `DebugBranchOtaManager` and displays them on the debug-only **VER** (`DebugVersionScreen`) page with baked-in `BuildConfig.BUILD_BRANCH` & `BUILD_COMMIT_SHA`.

## Unit Test Suites (11 suites in `app/src/test/java/com/veryinterestingcam/app/`)
1. `BeforeAfterLutCalibratorTest.kt`
2. `ColorSpacesAndToneCurveTest.kt`
3. `CpuBurnInAndAudioTest.kt`
4. `DebugBranchOtaManagerTest.kt`
5. `LinearPreprocessorAndMeterTest.kt`
6. `LiveConfigSyncManagerTest.kt`
7. `Lut3DTest.kt`
8. `MultiPhotoTasteExtractorTest.kt`
9. `OpticalLightAndColorTest.kt`
10. `OtaUpdateManagerTest.kt`
11. `PresetJsonCodecAndRepoTest.kt`

## Offline Verification (No Maven Network Needed)
```bash
ANDROID_JAR=/opt/android-sdk/platforms/android-35/android.jar
KOTLIN_STDLIB=/usr/share/gradle/lib/kotlin-stdlib-1.9.22.jar
JUNIT_JAR=/usr/share/gradle-8.8/lib/junit-4.13.2.jar
HAMCREST_JAR=/usr/share/gradle-8.8/lib/hamcrest-core-1.3.jar
ANNOTATIONS_JAR=$(ls /usr/share/gradle/lib/annotations-*.jar /usr/share/gradle-8.8/lib/annotations-*.jar 2>/dev/null | head -n 1)
KOTLIN_CP=$(echo /usr/share/gradle/lib/kotlin-compiler-embeddable-*.jar):$(echo /usr/share/gradle/lib/kotlin-stdlib-*.jar):$(echo /usr/share/gradle/lib/kotlin-reflect-*.jar):$(echo /usr/share/gradle/lib/kotlin-script-runtime-*.jar):$(echo /usr/share/gradle/lib/trove4j-*.jar):$ANNOTATIONS_JAR
# Compile pure-Kotlin core (excluding MediaStoreRepository.kt), compile & run all 10 JUnit 4 suites, then verify aapt2 compile/link.
```
