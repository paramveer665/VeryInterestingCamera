# !Cam — NotBoringCamera (Native Android)

A tactile, hardware-inspired Android camera app (Kotlin, Jetpack Compose, CameraX, OpenGL ES 3.0) built around two core ideas:

1. **Match Your Editing Taste**: Pick **1–5 edited photos** from your phone gallery to extract a unified editable taste preset (tone curve, matte fade, white balance, split toning, 8-band selective HSL, film grain, optical vignette, highlight halation, OKLab 5-swatch palette, consistency score, and style tags) — or pick a **Before / After pair** to calibrate an exact **17³ 3D LUT** using ridge-regularized 3×4 affine fitting, monotone per-channel residual curves, trilinear 3D lattice residual splatting, and 12-iteration Jacobi Laplacian diffusion.
2. **Burn It In Straight Out of Camera**: Preview your preset or calibrated 3D LUT live at 60fps in the OpenGL ES 3.0 viewfinder (with interactive drag **RAW ↔ BURN-IN** split curtain), tweak dials on a tactile knurled thumbwheel with synthesized mechanical click audio & haptics, and burn the exact color grade, crop aspect ratio, optional gallery/instant/film print border, and quartz `'YY MM DD` date stamp straight into saved JPEGs in `DCIM/NotBoringCam`.

---

## Features

- **Tactile !Camera-Inspired Hardware UI**
  - Matte graphite chassis (`#141517`), brushed anodized deck, beveled keycaps with LED status dots, ceramic & signal-orange two-stage shutter button, and monospace LCD telemetry strip.
  - **Machined Knurled Thumbwheel** switching across `PRESET`, `EV`, `WARM`, `GRAIN`, `LUT`, and `ZOOM` with procedural 44.1 kHz mechanical click/detent sounds and `VibrationEffect` haptics.
  - Live aspect-ratio matte framing (`4:3`, `3:2`, `16:9`, `1:1`, `65:24` XPan), grid overlays (`3×3`, Golden Ratio, Crosshair), tap-to-focus bracket reticle, pinch-to-zoom, self-timer (`3s`/`10s`), flash/torch cycling, and interactive **Split Compare Curtain**.
- **8 Curated Factory Presets**
  - `SUPER`, `GOLD 200`, `PORTRA 400`, `800T HALO`, `CHROME`, `TRI-X NOIR`, `MATTE 90S`, and `SLIDE 64`.
- **Dual-Mode Taste Matcher**
  - **Multi-Photo Taste Profile (1–5 edited photos)** via Android Photo Picker (`PickMultipleVisualMedia`).
  - **Before / After Exact 3D LUT Calibration** reporting **PSNR (dB)**, **Mean OKLab ΔE**, **Gamut Coverage (%)**, and scene alignment warnings.
- **Full Preset Lab**
  - Press-and-hold live original comparison preview, 5 tuning tabs (`TONE`, `COLOR`, `HSL` 8-band selector, `OPTICS`, `BURN-IN`), duplicate/delete custom presets, and **Adobe `.cube` LUT import/export**.
- **Film Roll**
  - Contact-sheet grid reading directly from `DCIM/NotBoringCam` with preset badges, full-screen viewer, native Share sheet, and delete confirmation.

---

## Architecture

```text
app/src/main/java/com/notboringcam/app/
├── model/       PresetModels.kt, BuiltInPresets.kt
├── color/       RgbImage.kt, ColorSpaces.kt, ToneCurveEvaluator.kt,
│                Lut3D.kt, Lut3DGenerator.kt, MultiPhotoTasteExtractor.kt,
│                BeforeAfterLutCalibrator.kt, CpuBurnInProcessor.kt
├── gl/          ShaderSources.kt, CameraGlRenderer.kt, ImageBurnInProcessor.kt
├── imaging/     BitmapImageAdapter.kt
├── data/        PresetJsonCodec.kt, PresetRepository.kt, MediaStoreRepository.kt
├── audio/       TactileSoundSynthesizer.kt, TactileFeedbackEngine.kt
├── camera/      CameraController.kt
├── ui/          CameraViewModel.kt, theme/Theme.kt,
│                components/HardwareControls.kt, components/ViewfinderOverlay.kt,
│                screens/CameraScreen.kt, TasteMatcherScreen.kt,
│                PresetLabScreen.kt, FilmRollScreen.kt
└── MainActivity.kt
```

Notice how `model`, `color`, `data`, and `audio/TactileSoundSynthesizer.kt` are pure Kotlin with zero Android framework dependencies, guaranteeing fast deterministic JVM unit tests and clean separation between color science and UI.

---

## Building & Installing on Android

Requirements:
- Android Studio **Koala / Ladybug+** (or JDK 17 + Android SDK Platform 35)
- Physical Android device running **Android 8.0+ (API 26+)** with OpenGL ES 3.0 support (recommended for CameraX live preview)

### Build Debug APK
```bash
cd NotBoringCamera
./gradlew assembleDebug
```
Install onto a connected device via ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Run JVM Unit Tests
```bash
./gradlew testDebugUnitTest
```

### Stack & Versions
- **AGP**: `8.5.2` · **Gradle**: `8.8` · **Kotlin**: `2.0.21`
- **Compile/Target SDK**: `35` · **Min SDK**: `26`
- **Compose BOM**: `2024.10.01` · **Material 3** · **CameraX**: `1.4.0` · **OpenGL ES**: `3.0` (`#version 300 es`)
