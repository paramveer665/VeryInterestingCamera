# VeryInteresting Camera (Native Android)

[![Android CI](https://github.com/paramveer665/VeryInterestingCamera/actions/workflows/android-ci.yml/badge.svg)](https://github.com/paramveer665/VeryInterestingCamera/actions/workflows/android-ci.yml)
[![License: MITNC](https://img.shields.io/badge/License-MITNC-orange.svg)](LICENSE)

A tactile, hardware-inspired Android camera app (Kotlin, Jetpack Compose, CameraX `1.4.0`, Camera2 Interop, OpenGL ES `3.0`) built around two core ideas:

1. **Match Your Editing Taste**: Pick **1–5 edited photos** from your phone gallery to extract a unified editable taste preset (tone curve, matte fade, highlight roll-off, subtle bloom, white balance, split toning, 8-band selective HSL, film grain, optical vignette, highlight halation, OKLab 5-swatch palette, consistency score, and style tags) — or pick a **Before / After pair** to calibrate an exact **17³ 3D LUT** using ridge-regularized 3×4 affine fitting, monotone per-channel residual curves, trilinear 3D lattice residual splatting, 12-iteration Jacobi Laplacian diffusion, soft corner anchoring, and neutral diagonal monotonicity enforcement.
2. **Burn It In Straight Out of Camera**: Preview your preset or calibrated 3D LUT live in the OpenGL ES `3.0` viewfinder (with interactive drag **RAW ↔ BURN-IN** split curtain, real-time RGB/Luma histogram, scene advisories, and live-only clipping zebras), tweak dials on a tactile knurled thumbwheel with synthesized mechanical click audio & haptics, and burn the exact color grade, crop aspect ratio, optional gallery/instant/film print border, and quartz `'YY MM DD` date stamp straight into saved JPEGs in `DCIM/VeryInterestingCam`.

---

## Pure Over-The-Air (`.dex` Hot-Swap) & Branch Workflow

**VeryInteresting Camera** uses a **Pure OTA** architecture powered by a 3-module split (`:host-api`, `:payload`, `:app` with `sideload` and `play` flavors) so feature and bug-fix updates ship silently in-app without reinstalling APKs:

1. **Release Branch (`feat/very-interesting-camera`)**:
   - Every push/merge into `feat/very-interesting-camera` builds, ECDSA P-256 signs, and publishes **`assets/hot/release/payload.dex`** + **`assets/hot/release/latest.json`**.
   - Installed **`sideload` Release APKs** silently verify the signature (`HotBundleCrypto.kt` SPKI public key) and hot-swap the updated payload in memory on resume (or via `APPLY NOW`).
   - Rare native shell changes (`HostContract.kt`, manifest permissions, `.so` libs) bump `SHELL_ABI_VERSION` and use silent Android 12+ `PackageInstaller` self-updates in `sideload`.
2. **Debug Branch Testing (`feat/*`, `bug/*`)**:
   - Always branch new features and fixes **from `feat/very-interesting-camera`**.
   - Every push publishes **`assets/hot/debug/payload.dex`** + **`assets/hot/debug/latest.json`** on that branch so you can switch and test it live inside the **`sideload` Debug app** (**VER** screen).
   - When you **approve** a branch in the Debug app (via [`.github/workflows/promote-branch.yml`](.github/workflows/promote-branch.yml)), it merges into **`feat/very-interesting-camera`**, triggering CI to publish the new signed release `.dex` directly to your Release app.
3. **Silent Live Sync (`assets/live/config.json`)**:
   - Tuning parameters, flags, and validated GLSL overrides apply instantaneously in the background without even reloading `.dex`.
4. **Play Flavor Compliance**:
   - The `play` flavor (`VeryInterestingCamera-play-release-apk`) intentionally excludes dynamic classloaders (`InMemoryDexClassLoader`) and sideload install permissions.

Direct downloads & releases:
- **Release Hot-Swap Bundle**: [`assets/hot/release/latest.json`](assets/hot/release/latest.json) + `assets/hot/release/payload.dex`
- **Debug Hot-Swap Bundle**: `assets/hot/debug/latest.json` + `assets/hot/debug/payload.dex` (per branch)
- **Live Sync Config**: [`assets/live/config.json`](assets/live/config.json)
- **Bootstrap Shell APKs (Actions Artifacts)**: Open the **Actions** tab, select the latest green **Android CI** run on `feat/very-interesting-camera`, and download **`VeryInterestingCamera-sideload-release-apk`** (for Release) or **`VeryInterestingCamera-sideload-debug-apk`** (for Debug).
- **Tagged GitHub Releases**: Push a version tag (e.g. `git tag v1.3.0 && git push origin v1.3.0`) or manually run **Actions → Android Release** ([`.github/workflows/android-release.yml`](.github/workflows/android-release.yml)) to publish a formal GitHub Release entry.

Required / optional signing secrets (**Settings → Secrets and variables → Actions**):
- **`OTA_SIGNING_PRIVATE_KEY`** *(required)*: ECDSA P-256 private key (matching the public SPKI key embedded in `HotBundleCrypto.kt`) used by CI to sign every `.dex` hot-swap bundle.
- **`KEYSTORE_BASE64`**, **`KEYSTORE_PASSWORD`**, **`KEY_ALIAS`**, **`KEY_PASSWORD`** *(optional)*: Release APK signing keystore; falls back to the cached debug keystore if unset.
```bash
keytool -genkeypair -v -keystore release.jks -alias vicam -keyalg RSA -keysize 2048 -validity 10000
gh secret set KEYSTORE_BASE64 -R paramveer665/VeryInterestingCamera < <(base64 -w0 release.jks)
gh secret set KEYSTORE_PASSWORD -R paramveer665/VeryInterestingCamera && gh secret set KEY_ALIAS -R paramveer665/VeryInterestingCamera && gh secret set KEY_PASSWORD -R paramveer665/VeryInterestingCamera
```

---

## Features

- **Tactile Hardware-Inspired UI**
  - Matte graphite chassis (`#141517`), brushed anodized deck, beveled keycaps with LED status dots, ceramic & signal-orange two-stage shutter button, and monospace LCD telemetry strip.
  - **Machined Knurled Thumbwheel** switching across `PRESET`, `EV`, `WARM`, `GRAIN`, `LUT`, and `ZOOM` with procedural 44.1 kHz mechanical click/detent sounds and `VibrationEffect` haptics.
  - **Optics, RAW & Light Metering Rail** (`HL`, `AE-L`, `CLEAN`/`STD`/`FLAT`, `RAW+J`/`MSTR`, `HIST`, `ZBR`).
  - Live aspect-ratio matte framing (`4:3`, `3:2`, `16:9`, `1:1`, `65:24` XPan), grid overlays (`3×3`, Golden Ratio, Crosshair), tap-to-focus bracket reticle, pinch-to-zoom, self-timer (`3s`/`10s`), flash/torch cycling, and interactive **Split Compare Curtain**.
- **Optical & Light Science Upgrades (`OPT-001` – `OPT-007`)**
  - **Decoupled Sensor EV + HL-Safe (ETTR)**: Hardware exposure compensation applies strictly at the optical sensor (never doubled in the shader); `HL` biases exposure `-0.5 EV` while lifting linear shadows/midtones and strengthening the highlight shoulder.
  - **Linear-Light White Balance & Filmic Highlight Roll-Off**: White balance and rational chromaticity-preserving highlight compression (`highlightRolloff`) run in extended unclamped linear light prior to sRGB encoding.
  - **12-Tap Dual-Ring Optical PSF Halation & Pro-Mist Bloom**: Circular 12-tap linear scatter kernel driving filmic halation and soft diffusion bloom before final roll-off.
  - **Clean Camera2 ISP Pre-Processing & RAW `.dng`**: `CLEAN`/`FLAT` ISP modes via `Camera2Interop` (`EDGE_MODE_OFF`, `NOISE_REDUCTION_MODE_MINIMAL`, high-quality shading/CA correction, OIS ON), `AE-L`/`AWB-L` lock, synchronized `RAW_SENSOR` `.dng` + JPEG capture via `DngCreator`, optional ungraded `MASTER` JPEG save, and pure-Kotlin `LinearLightPreprocessor` (raw normalization, magenta highlight reconstruction, OKLab shadow-only chroma denoise).
  - **Real-Time Light Metering & Live Zebras**: 32-bin RGB + Luma histogram (`ImageAnalysis` `RGBA_8888`, ~6 Hz), highlight clip %, shadow crush %, DR stops, McCamy Kelvin CCT, scene advisories, and live-only diagonal highlight/shadow clipping zebras (`CAMERA_FRAGMENT_SHADER` only — never burned into saved photos).
  - **1-LSB TPDF Anti-Banding Dither & Full Optical EXIF**: Triangular-PDF dithering prevents sky/vignette banding in 8-bit JPEG output while preserving `Make`, `Model`, `FNumber`, `ExposureTime`, `ISO`, `FocalLength`, `FocalLength35mm`, `WhiteBalance`, `Flash`, `DateTimeOriginal`, `ExposureBias`, and `GPS` metadata alongside `VeryInteresting Camera` preset/ISP/HL-Safe notes.
  - **Skin-Tone Protection & Gamut-Safe 3D LUTs**: Smooth elliptical HSL skin mask (`skinProtection`) moderates aggressive HSL and saturation shifts on human skin while keeping skies and backgrounds fully graded; `MultiPhotoTasteExtractor` estimates upper-tail highlight roll-off/bloom; `BeforeAfterLutCalibrator` anchors sparse neutral corners and enforces neutral-axis monotonicity.
- **8 Curated Factory Presets**
  - `SUPER`, `GOLD 200`, `PORTRA 400`, `800T HALO`, `CHROME`, `TRI-X NOIR`, `MATTE 90S`, and `SLIDE 64`.
- **Dual-Mode Taste Matcher & Preset Lab**
  - **Multi-Photo Taste Profile (1–5 edited photos)** via Android Photo Picker (`PickMultipleVisualMedia`).
  - **Before / After Exact 3D LUT Calibration** reporting **PSNR (dB)**, **Mean OKLab ΔE**, **Gamut Coverage (%)**, and scene alignment warnings.
  - **Full Preset Lab** with press-and-hold original compare, 5 tabs (`TONE` incl. `HL ROLL-OFF`, `COLOR` incl. `SKIN PROTECT`, `HSL` 8-band selector, `OPTICS` incl. `OPTICAL BLOOM`, `BURN-IN`), duplicate/delete, and **Adobe `.cube` import/export**.
- **Film Roll**
  - Contact-sheet grid reading directly from `DCIM/VeryInterestingCam` with preset badges, full-screen viewer, native Share sheet, and delete confirmation.

---

## Architecture

```text
host-api/src/main/java/com/veryinterestingcam/host/
└── HostContract.kt      SHELL_ABI_VERSION & Host/Payload ABI interfaces

payload/src/main/java/com/veryinterestingcam/app/
├── PayloadEntryPointImpl.kt
├── model/       PresetModels.kt, BuiltInPresets.kt
├── color/       RgbImage.kt, ColorSpaces.kt, ToneCurveEvaluator.kt,
│                Lut3D.kt, Lut3DGenerator.kt, MultiPhotoTasteExtractor.kt,
│                BeforeAfterLutCalibrator.kt, LinearLightPreprocessor.kt,
│                LightMeterAnalyzer.kt, CpuBurnInProcessor.kt
├── gl/          ShaderSources.kt, CameraGlRenderer.kt, ImageBurnInProcessor.kt
├── imaging/     BitmapImageAdapter.kt
├── data/        PresetJsonCodec.kt, PresetRepository.kt, MediaStoreRepository.kt
├── audio/       TactileSoundSynthesizer.kt, TactileFeedbackEngine.kt
├── camera/      CameraController.kt, Camera2RawCaptureHelper.kt
├── update/      OtaUpdateManager.kt, DebugBranchOtaManager.kt,
│                LiveConfigSyncManager.kt, DebugTokenStore.kt, OtaUpdateInstaller.kt
└── ui/          CameraViewModel.kt, theme/Theme.kt,
                 components/HardwareControls.kt, components/ViewfinderOverlay.kt,
                 screens/CameraScreen.kt, TasteMatcherScreen.kt,
                 PresetLabScreen.kt, FilmRollScreen.kt, DebugVersionScreen.kt

app/src/
├── main/        MainActivity.kt, ShellHostBridge.kt
├── sideload/    hotswap/ (HotBundleCrypto, HotBundleManifest, HotBundleDownloader,
│                HotSwapSlotStore, HotSwapPayloadManager, SilentPackageInstaller)
└── play/        HostBridgeFactory.kt (zero dynamic classloaders / install perms)
```

`model`, `color`, `data`, and `audio/TactileSoundSynthesizer.kt` are pure Kotlin with zero Android framework dependencies, enabling fast deterministic JVM unit tests.

See [TICKETS.md](TICKETS.md) for the complete optical engineering audit and implementation backlog (`OPT-001` through `OPT-008`, all `DONE`).

---

## Building Locally

Requirements:
- Android Studio **Koala / Ladybug+** (or JDK 17 + Android SDK Platform 35)
- Physical Android device running **Android 8.0+ (API 26+)** with OpenGL ES 3.0 support

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Release Signing Secrets (Optional)
If `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` secrets are not set, release builds fall back to debug signing so APKs remain directly installable. Set all four secrets in **Settings → Secrets and variables → Actions** to sign with your production keystore automatically.

### Stack & Versions
- **AGP**: `8.5.2` · **Gradle**: `8.8` · **Kotlin**: `2.0.21`
- **Compile/Target SDK**: `35` · **Min SDK**: `26`
- **Compose BOM**: `2024.10.01` · **Material 3** · **CameraX**: `1.4.0` · **OpenGL ES**: `3.0` (`#version 300 es`)

---

## License

Licensed under the **MIT Non-Commercial License (MITNC)** — see [LICENSE](LICENSE) for details.
