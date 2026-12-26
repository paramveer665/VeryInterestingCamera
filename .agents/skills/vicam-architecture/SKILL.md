---
name: vicam-architecture
description: Complete knowledge architecture map of VeryInteresting Camera — 3-module layout (:host-api, :payload, :app), Where-to-Edit routing table, camera/shader/color/Pure-OTA hot-swap pipelines, 16 unit test suites, and offline verification commands. Use before modifying code so you jump directly to the right files without scanning the whole repo.
---

# VeryInteresting Camera — Codebase Knowledge Architecture

## Quick Facts
- **Package / App ID**: `com.veryinterestingcam.app` (`sideloadDebug` = `com.veryinterestingcam.app.debug`)
- **3-Module Pure-OTA Architecture**:
  - `:host-api` (`com.veryinterestingcam.host`): Stable Shell↔Payload ABI contract (`SHELL_ABI_VERSION = 1`).
  - `:payload` (`namespace = "com.veryinterestingcam.payload"`, Kotlin pkg `com.veryinterestingcam.app.*`): Feature code, Compose UI, CameraX/Camera2/GL/color/audio/update. Zero `R.*` or `app.BuildConfig` refs. Built into single-DEX `payload.dex` by `:payload:buildHotPayloadDex`.
  - `:app` (Thin Shell APK) with `distribution` flavors:
    - `sideload`: Bundles `assets/builtin-payload.dex` fallback, hot-swaps ECDSA P-256–signed `payload.dex` in memory via `InMemoryDexClassLoader`, and uses silent Android 12+ `PackageInstaller` (`USER_ACTION_NOT_REQUIRED`) for rare `SHELL_ABI_VERSION` bumps.
    - `play`: Links `:payload` directly via `playImplementation(project(":payload"))` with **zero** dynamic classloaders or sideload install permissions.
- **Stack**: Kotlin `2.0.21`, Jetpack Compose (BOM `2024.10.01`), Material 3, CameraX `1.4.0`, Camera2 Interop, OpenGL ES `3.0` (`#version 300 es`)
- **SDK**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, `AGP = 8.5.2`, `Gradle = 8.8`, `JVM = 17`
- **Versioning**: `app/build.gradle.kts` (`APP_VERSION_NAME` / `APP_VERSION_CODE` env vars; fallback `"1.3.0"` / `1`)

## "Where to Edit" Routing Table

| If you need to change… | Go directly to… |
| :--- | :--- |
| Shell↔Payload ABI contract / `SHELL_ABI_VERSION` | `host-api/src/main/java/com/veryinterestingcam/host/HostContract.kt` |
| App version / SDK / deps / flavors / signing | `app/build.gradle.kts`, `payload/build.gradle.kts`, `gradle/libs.versions.toml` |
| Thin Shell Activity & flavor bridge interface | `app/src/main/java/com/veryinterestingcam/app/MainActivity.kt`, `ShellHostBridge.kt` |
| Sideload Hot-Swap Engine (manifest, ECDSA P-256, slot store, downloader, runtime loader) | `app/src/sideload/java/com/veryinterestingcam/app/hotswap/{HotBundleManifest,HotBundleCrypto,HotSwapSlotStore,HotBundleDownloader,HotSwapPayloadManager}.kt` |
| Rare silent Android 12+ Shell self-updater | `app/src/sideload/java/com/veryinterestingcam/app/hotswap/{SilentPackageInstaller,SilentInstallReceiver,PackageReplacedReceiver}.kt`, `app/src/sideload/AndroidManifest.xml` |
| Play-compliant static bridge (zero DCL / zero install perms) | `app/src/play/java/com/veryinterestingcam/app/HostBridgeFactory.kt` |
| Hot-swappable app entry point, permissions, `BackHandler`, Pure-OTA dialog | `payload/src/main/java/com/veryinterestingcam/app/PayloadEntryPointImpl.kt` |
| Global UI state, navigation back stack, dial actions, capture flow, live sync | `payload/src/main/java/com/veryinterestingcam/app/ui/CameraViewModel.kt` |
| Main camera viewfinder, optics rail, dial deck, shutter button | `payload/src/main/java/com/veryinterestingcam/app/ui/screens/CameraScreen.kt` |
| Film roll grid, full-screen viewer, share/delete | `payload/src/main/java/com/veryinterestingcam/app/ui/screens/FilmRollScreen.kt` |
| Preset Lab editor, 5 tabs, `.cube` import/export | `payload/src/main/java/com/veryinterestingcam/app/ui/screens/PresetLabScreen.kt` |
| Taste Matcher (1–5 photos) & Before/After 17³ LUT UI | `payload/src/main/java/com/veryinterestingcam/app/ui/screens/TasteMatcherScreen.kt` |
| `KnurledDialWheel`, `HardwareSlider`, keycaps, swatches, haptics | `payload/src/main/java/com/veryinterestingcam/app/ui/components/HardwareControls.kt` |
| Grid overlays, focus reticle, histogram overlay, split curtain | `payload/src/main/java/com/veryinterestingcam/app/ui/components/ViewfinderOverlay.kt` |
| Colors, typography, hardware theme palette (`ViColors`) | `payload/src/main/java/com/veryinterestingcam/app/ui/theme/Theme.kt` |
| CameraX binding, EV/zoom/flash/AE-AWB lock, ISP modes, `ImageAnalysis` | `payload/src/main/java/com/veryinterestingcam/app/camera/CameraController.kt` |
| Camera2 `RAW_SENSOR` `.dng` capture helper | `payload/src/main/java/com/veryinterestingcam/app/camera/Camera2RawCaptureHelper.kt` |
| GLSL ES 3.0 shaders + live `gradeFunctionsGlslOverride` builders | `payload/src/main/java/com/veryinterestingcam/app/gl/ShaderSources.kt` |
| Live viewfinder OpenGL ES renderer | `payload/src/main/java/com/veryinterestingcam/app/gl/CameraGlRenderer.kt` |
| Still photo GPU burn-in + frame + date stamp | `payload/src/main/java/com/veryinterestingcam/app/gl/ImageBurnInProcessor.kt` |
| CPU fallback grading, calibration scene, TPDF dither | `payload/src/main/java/com/veryinterestingcam/app/color/CpuBurnInProcessor.kt` |
| OKLab / linear sRGB / HSL / skin mask conversions | `payload/src/main/java/com/veryinterestingcam/app/color/ColorSpaces.kt` |
| Tone curve evaluation & highlight roll-off | `payload/src/main/java/com/veryinterestingcam/app/color/ToneCurveEvaluator.kt` |
| 3D LUT data structure & `.cube` parser/exporter | `payload/src/main/java/com/veryinterestingcam/app/color/Lut3D.kt`, `Lut3DGenerator.kt` |
| 1–5 photo taste extraction | `payload/src/main/java/com/veryinterestingcam/app/color/MultiPhotoTasteExtractor.kt` |
| Before/After 17³ LUT ridge/Jacobi calibrator | `payload/src/main/java/com/veryinterestingcam/app/color/BeforeAfterLutCalibrator.kt` |
| Real-time RGB/Luma histogram, CCT, clip/crush, advisories | `payload/src/main/java/com/veryinterestingcam/app/color/LightMeterAnalyzer.kt` |
| RAW highlight reconstruction & shadow chroma denoise | `payload/src/main/java/com/veryinterestingcam/app/color/LinearLightPreprocessor.kt` |
| Bitmap decoding, rotation/mirroring, optical EXIF preservation | `payload/src/main/java/com/veryinterestingcam/app/imaging/BitmapImageAdapter.kt` |
| Preset data models (`CameraPreset`, `ColorGradeParams`, etc.) | `payload/src/main/java/com/veryinterestingcam/app/model/PresetModels.kt` |
| 8 built-in factory presets | `payload/src/main/java/com/veryinterestingcam/app/model/BuiltInPresets.kt` |
| Preset JSON codec & local/remote preset merge | `payload/src/main/java/com/veryinterestingcam/app/data/PresetJsonCodec.kt`, `PresetRepository.kt` |
| Saving/loading JPEGs & DNGs in `DCIM/VeryInterestingCam` | `payload/src/main/java/com/veryinterestingcam/app/data/MediaStoreRepository.kt` |
| Procedural click/detent audio & vibration haptics | `payload/src/main/java/com/veryinterestingcam/app/audio/TactileSoundSynthesizer.kt`, `TactileFeedbackEngine.kt` |
| Silent live config sync (`assets/live/config.json`) | `payload/src/main/java/com/veryinterestingcam/app/update/LiveConfigSyncManager.kt`, `assets/live/config.json` |
| Rare Shell APK manifest checker & SHA-256 verifier | `payload/src/main/java/com/veryinterestingcam/app/update/OtaUpdateManager.kt`, `OtaUpdateInstaller.kt`, `app/src/main/res/xml/file_paths.xml` |
| Debug-only branch hot-swap discovery, FIFO queue & **VER** screen | `payload/src/main/java/com/veryinterestingcam/app/update/DebugBranchOtaManager.kt`, `payload/src/main/java/com/veryinterestingcam/app/ui/screens/DebugVersionScreen.kt`, `app/src/debug/res/values/strings.xml` |
| Android Manifest, themes, strings, API 27+ attrs | `app/src/main/AndroidManifest.xml`, `app/src/main/res/values*/` |
| CI/CD, ECDSA hot-bundle signing, FIFO promotion, release workflow | `.github/workflows/android-ci.yml`, `.github/workflows/promote-branch.yml`, `.github/workflows/android-release.yml` |
| Engineering backlog / completed optical tickets | `TICKETS.md` |

## Runtime Pipelines
1. **Live Viewfinder**: `CameraController` → `SurfaceTexture` → `CameraGlRenderer` (`CAMERA_FRAGMENT_SHADER` or live-synced `gradeFunctionsGlslOverride` with safe fallback + live-only zebras + split curtain) + `ImageAnalysis` (`RGBA_8888`, ~6 Hz) → `LightMeterAnalyzer` → `LiveHistogramOverlay`.
2. **Still Capture & Burn-In**: `CameraController` (JPEG + optional `RAW_SENSOR` DNG) → `CameraViewModel.processAndSaveCapture` → `BitmapImageAdapter` (EXIF + upright decode) → optional `MASTER` JPEG / `.dng` → `ImageBurnInProcessor` (`STILL_FRAGMENT_SHADER` or live-synced `gradeFunctionsGlslOverride`, no zebras) → `MediaStoreRepository` (`DCIM/VeryInterestingCam`).
3. **Four-Tier Pure-OTA Updates**:
   - **Tier 1 (Silent Live Config & GLSL Override)**: `assets/live/config.json` → `LiveConfigSyncManager.fetchAndCache` → merges `remotePresets`, `tuning`, `featureFlags`, and `gradeFunctionsGlslOverride` instantaneously with zero reload.
   - **Tier 2 (Release Signed `.dex` Hot-Swap)**: Default branch (`feat/very-interesting-camera`) publishes `assets/hot/release/{payload.dex,latest.json}` (ECDSA P-256). `HotSwapPayloadManager` downloads & verifies in background, stages atomically, and swaps cleanly on next launch/resume (or `APPLY NOW`) with crash-loop quarantine & rollback.
   - **Tier 3 (Debug Signed `.dex` Hot-Swap — No Merge Needed)**: Every branch push publishes `assets/hot/debug/{payload.dex,latest.json}`. **VI·Cam Debug** (`com.veryinterestingcam.app.debug`) auto-follows newer commits on the tracked branch and exposes 1-tap live switching/rollback (even to older builds) + strict FIFO #1 `APPROVE #1`/`REJECT` in **VER** (`DebugVersionScreen`).
   - **Tier 4 (Rare Shell ABI Silent Self-Update)**: When `SHELL_ABI_VERSION` increases, CI commits the Shell APK into `assets/releases/` / `assets/debug/`; `sideload` updates via silent Android 12+ `PackageInstaller` (`USER_ACTION_NOT_REQUIRED`) after the one-time "Install unknown apps" grant. `play` receives updates via Google Play.

## Unit Test Suites (16 suites)
- **`:payload` (`payload/src/test/java/com/veryinterestingcam/app/` — 11 suites)**:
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
- **`:app` `sideload` (`app/src/testSideload/java/com/veryinterestingcam/app/` — 4 suites)**:
  12. `HotBundleCryptoTest.kt`
  13. `HotBundleManifestTest.kt`
  14. `HotSwapSlotStoreTest.kt`
  15. `SilentPackageInstallerPolicyTest.kt`
- **`:app` shared (`app/src/test/java/com/veryinterestingcam/app/` — 1 suite)**:
  16. `HostAbiContractTest.kt`

## Offline Verification (No Maven Network Needed)
```bash
ANDROID_JAR=/opt/android-sdk/platforms/android-35/android.jar
KOTLIN_STDLIB=/usr/share/gradle/lib/kotlin-stdlib-1.9.22.jar
JUNIT_JAR=/usr/share/gradle-8.8/lib/junit-4.13.2.jar
HAMCREST_JAR=/usr/share/gradle-8.8/lib/hamcrest-core-1.3.jar
ANNOTATIONS_JAR=$(ls /usr/share/gradle/lib/annotations-*.jar /usr/share/gradle-8.8/lib/annotations-*.jar 2>/dev/null | head -n 1)
KOTLIN_CP=$(echo /usr/share/gradle/lib/kotlin-compiler-embeddable-*.jar):$(echo /usr/share/gradle/lib/kotlin-stdlib-*.jar):$(echo /usr/share/gradle/lib/kotlin-reflect-*.jar):$(echo /usr/share/gradle/lib/kotlin-script-runtime-*.jar):$(echo /usr/share/gradle/lib/trove4j-*.jar):$ANNOTATIONS_JAR
# Compile pure-Kotlin core across payload/ (excl. MediaStoreRepository.kt) + app/src/sideload/.../hotswap/,
# run all 15 pure-Kotlin JUnit 4 suites, cross-check openssl dgst -sha256 -sign vs HotBundleCrypto,
# run /opt/android-sdk/build-tools/35.0.0/d8 --release --min-api 26, and grep Play flavor cleanliness.
```
