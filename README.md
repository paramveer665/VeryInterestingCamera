# VeryInteresting Camera (Native Android)

[![Android CI](https://github.com/paramveer665/VeryInterestingCamera/actions/workflows/android-ci.yml/badge.svg)](https://github.com/paramveer665/VeryInterestingCamera/actions/workflows/android-ci.yml)
[![License: MITNC](https://img.shields.io/badge/License-MITNC-orange.svg)](LICENSE)

A tactile, hardware-inspired Android camera app (Kotlin, Jetpack Compose, CameraX `1.4.0`, Camera2 Interop, OpenGL ES `3.0`) built around two core ideas:

1. **Match Your Editing Taste**: Pick **1–5 edited photos** from your phone gallery to extract a unified editable taste preset (tone curve, matte fade, highlight roll-off, subtle bloom, white balance, split toning, 8-band selective HSL, film grain, optical vignette, highlight halation, OKLab 5-swatch palette, consistency score, and style tags) — or pick a **Before / After pair** to calibrate an exact **17³ 3D LUT** using ridge-regularized 3×4 affine fitting, monotone per-channel residual curves, trilinear 3D lattice residual splatting, 12-iteration Jacobi Laplacian diffusion, soft corner anchoring, and neutral diagonal monotonicity enforcement.
2. **Burn It In Straight Out of Camera**: Preview your preset or calibrated 3D LUT live in the OpenGL ES `3.0` viewfinder (with interactive drag **RAW ↔ BURN-IN** split curtain, real-time RGB/Luma histogram, scene advisories, and live-only clipping zebras), tweak dials on a tactile knurled thumbwheel with synthesized mechanical click audio & haptics, and burn the exact color grade, crop aspect ratio, optional gallery/instant/film print border, and quartz `'YY MM DD` date stamp straight into saved JPEGs in `DCIM/VeryInterestingCam`.

---

## Silent Live Sync & Over-The-Air (OTA) Updates

**VeryInteresting Camera** uses a two-tier update system so day-to-day changes appear automatically without forcing APK reinstalls:

1. **Silent Live Sync (`assets/live/config.json`)** — On every CI push, GitHub Actions bumps [`assets/live/config.json`](assets/live/config.json) with remote presets, hardware tuning (`dialPxPerDetent`, `meterIntervalMs`, `highlightProtectBiasEv`, `defaultJpegQuality`), feature flags (`hapticsEnabled`, `defaultHighlightProtect`, `defaultHistogramEnabled`, `defaultZebraEnabled`, `showMinorOtaBadge`), and optional validated GLSL shader overrides. The app fetches and applies these silently in the background on launch with **zero popup and zero reinstall**.
2. **Major Native APK Updates (`assets/releases/latest.json`)** — CI continues to build and archive signed release APKs into `assets/releases/v<version>/VeryInterestingCamera-v<version>-release.apk` with `SHA256SUMS.txt` and updates [`assets/releases/latest.json`](assets/releases/latest.json). The **`OTA!`** badge stays quiet for routine builds and only lights up when `majorNativeUpdate` is `true` (e.g. a `versionName` bump) or `minNativeVersionCode > installedVersionCode`.

Direct manual downloads:
- **Live Sync Config**: [`assets/live/config.json`](assets/live/config.json)
- **Versioned APK Archive**: [`assets/releases/`](assets/releases/README.md) (`assets/releases/v<version>/VeryInterestingCamera-v<version>-release.apk` + `SHA256SUMS.txt`)
- **Latest CI Artifacts**: Open the **Actions** tab, select the latest green **Android CI** run, and download `VeryInterestingCamera-debug-apk` or `VeryInterestingCamera-release-apk`.
- **Tagged Releases**: Push a version tag (e.g. `git tag v1.1.0 && git push origin v1.1.0`) to trigger [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml), which builds, updates `assets/releases/latest.json`, archives into `assets/releases/v1.1.0/`, and attaches the APK + checksums to a GitHub Release.

To pin a permanent production signing key across all OTA releases:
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
app/src/main/java/com/veryinterestingcam/app/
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
├── ui/          CameraViewModel.kt, theme/Theme.kt,
│                components/HardwareControls.kt, components/ViewfinderOverlay.kt,
│                screens/CameraScreen.kt, TasteMatcherScreen.kt,
│                PresetLabScreen.kt, FilmRollScreen.kt
└── MainActivity.kt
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
