# VeryInteresting Camera Optical Engineering, RAW & CI/CD Ticket Backlog

Audit performed from a light, rays, optics, and mobile photography perspective. Every ticket addresses a concrete gap affecting image fidelity, dynamic range, color accuracy, RAW capture, pre-processing cleanliness, or repeatable builds.

| Ticket | Priority | Area | Title | Status |
| :--- | :--- | :--- | :--- | :--- |
| **OPT-001** | P0 | Exposure / Metering | Decouple optical sensor EV from shader EV + Highlight-Safe (ETTR) metering | DONE |
| **OPT-002** | P0 | Color / Light Science | Linear-light white balance & chromaticity-preserving filmic highlight roll-off | DONE |
| **OPT-003** | P1 | Rays / Optics | 12-tap dual-ring linear optical PSF halation + Pro-Mist optical bloom | DONE |
| **OPT-004** | P0 | RAW / ISP Pre-Processing | Clean Camera2 ISP pre-processing, AE/AWB lock, real RAW (`.dng`), clean master & linear preprocessor | DONE |
| **OPT-005** | P1 | Light Metering | Real-time RGB histogram, dynamic range & Kelvin advisories, and GPU highlight zebras | DONE |
| **OPT-006** | P1 | Bit-Depth / Metadata | 1-LSB TPDF anti-banding dithering & full optical camera EXIF preservation | DONE |
| **OPT-007** | P1 | Color / Taste / LUT | Skin-tone protection guard, highlight roll-off taste extraction & gamut-safe 3D LUT calibration | DONE |
| **OPT-008** | P0 | CI/CD / Release | GitHub Actions Android CI/CD (test, lint, debug/release APK artifacts, tag releases) & repo publish | DONE |

---

## OPT-001 — Decouple Optical Sensor EV from Shader EV + Highlight-Safe (ETTR) Metering
- **Optical Problem**: User EV bias was applied to both the CameraX hardware sensor (`setExposureEv`) and again inside the OpenGL ES shader (`grade.exposureEv + evBias`), doubling every exposure adjustment and accelerating highlight clipping and shadow noise.
- **Root Cause**: `MainActivity` forwarded `state.evBias` to `CameraController.setExposureEv(...)` while `CameraGlRenderer` and `ImageBurnInProcessor` also added `evBias` to `grade.exposureEv`.
- **Solution**: Track `supportsHardwareEv` from `CameraInfo.exposureState`. Apply user `evBias` strictly to the optical sensor when supported (using shader `digitalEvFallback` only when hardware EV is unavailable). Add **HL-Safe (ETTR)** mode (`highlightProtectEnabled`) that biases the optical sensor `-0.5 EV` to preserve bright skies/highlights while applying a gentle shadow/midtone linear lift and boosted highlight shoulder in the shader.
- **Acceptance Criteria**:
  - Hardware-supported EV applies once at the sensor, never doubled in the shader.
  - HL-Safe mode lifts shadows/midtones while keeping linear highlights below `1.0`.
  - Unit tests cover EV decoupling and HL-Safe shoulder behavior.

## OPT-002 — Linear-Light White Balance & Chromaticity-Preserving Filmic Highlight Roll-Off
- **Optical Problem**: Applying white balance in gamma-encoded sRGB introduces hue twists on bright colors, and clamping `srgbToLinear(c) * evMult` at `1.0` clips bright sunsets, lamps, and warm skin unevenly into harsh neon yellow/pink.
- **Root Cause**: `applyWhiteBalance` ran after `linearToSrgb`, and exposure multiplication hard-clamped at `1.0`.
- **Solution**: Move white balance into extended linear light (`applyLinearWhiteBalance`), add `highlightRolloff` (`0..1`) to `ColorGradeParams` across models/factory presets/JSON/Preset Lab, and apply a uniform-scaling rational filmic shoulder (`applyHighlightRolloff`) with organic specular desaturation before encoding back to sRGB.
- **Acceptance Criteria**:
  - Linear exposure > `1.0` retains hue angle under filmic roll-off.
  - Unclamped linear `2.5` compresses smoothly under `1.0`.
  - Presets serialize/deserialize `highlightRolloff` cleanly with backward-compatible default `0.30`.

## OPT-003 — 12-Tap Dual-Ring Linear Optical PSF Halation + Pro-Mist Optical Bloom
- **Optical Problem**: A 5-tap `max()` kernel in gamma sRGB produces cross-shaped starburst artifacts and harsh blotchy edges around light sources.
- **Root Cause**: Sparse axis-aligned sampling and `max()` reduction in non-linear gamma space.
- **Solution**: Add `bloom` (`0..1`, Pro-Mist optical diffusion veil) to `ColorGradeParams`. Replace the 5-tap `max()` block in both `CAMERA_FRAGMENT_SHADER` and `STILL_FRAGMENT_SHADER` with a 12-tap dual-ring circular PSF scatter kernel in linear light (4 inner diagonal + 8 outer circular taps) driving warm red-amber filmic halation and soft optical bloom via energy-conserving linear screen before highlight roll-off.
- **Acceptance Criteria**:
  - Both camera and still fragment shaders compile and link in WebGL2 GLSL ES `3.00` with `uBloom` and `uHighlightRolloff` active.
  - Circular scatter replaces boxy cross-shaped halation.

## OPT-004 — Clean Camera2 ISP Pre-Processing, AE/AWB Lock, Real RAW (`.dng`) + Clean Master & Linear Pre-Processor
- **Optical Problem**: Mobile ISPs apply aggressive edge oversharpening and watercolor noise reduction that ruin fine texture before color grading; photographers also lack AE/AWB lock, ungraded clean master saves, and true RAW `.dng` capture.
- **Root Cause**: CameraX `Preview`/`ImageCapture` used default vendor ISP tuning with no `Camera2Interop` control, no RAW `DngCreator` capture helper, and no linear-light pre-processor utilities.
- **Solution**:
  - Add `PreProcessingMode` (`CLEAN`, `STD`, `FLAT`) applied via CameraX `Camera2Interop.Extender` (`EDGE_MODE_OFF`, `NOISE_REDUCTION_MODE_MINIMAL`, `SHADING_MODE_HIGH_QUALITY`, `COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY`, OIS ON).
  - Add `setAeAwbLock(locked)` via `Camera2CameraControl`.
  - Add `Camera2RawCaptureHelper` capturing synchronized `RAW_SENSOR` + `JPEG` into Adobe `.dng` via `DngCreator`, saved alongside the burned-in JPEG (`image/x-adobe-dng`) in `DCIM/VeryInterestingCam`, plus optional ungraded `MASTER` JPEG save.
  - Add pure-Kotlin `LinearLightPreprocessor` (16-bit raw normalization, clipped-highlight magenta reconstruction, OKLab shadow-only chroma denoising keeping luminance sharp).
- **Acceptance Criteria**:
  - Core/helper compiles cleanly against `android-35/android.jar`.
  - Unit tests verify raw normalization, magenta highlight reconstruction, and luminance-preserving shadow chroma denoise.

## OPT-005 — Real-Time Light Metering: Live RGB Histogram, Scene Advisories & GPU Highlight Zebras
- **Optical Problem**: Without clipping meters, photographers accidentally blow skies or crush shadows before noticing on a dim outdoor screen.
- **Root Cause**: No `ImageAnalysis` metering stream or viewfinder clipping overlay.
- **Solution**:
  - Add pure-Kotlin `LightMeterAnalyzer` computing 32-bin RGB + Luma histograms, highlight clip %, shadow crush %, dynamic-range stops, McCamy CCT Kelvin estimate, and concise scene advisories.
  - Add `uZebraEnabled` / `uZebraPhase` **strictly to `CAMERA_FRAGMENT_SHADER`** (never burned into saved stills!) flagging clipped highlights with amber/crimson stripes and crushed blacks with subtle cobalt crosshatch.
  - Wire CameraX `ImageAnalysis` (`RGBA_8888`, `KEEP_ONLY_LATEST`, throttled ~6 Hz) to a matte OLED `LiveHistogramOverlay` in the viewfinder.
- **Acceptance Criteria**:
  - `STILL_FRAGMENT_SHADER` does NOT contain zebra uniforms/logic.
  - Unit tests confirm clip %, crush %, dynamic range stops, Kelvin direction, and RGBA buffer parity.

## OPT-006 — Anti-Banding TPDF Dithering & Full Optical Camera EXIF Preservation
- **Optical Problem**: Smooth 8-bit skies, matte fades, and optical vignettes posterize into visible bands, and writing a fresh bitmap JPEG strips original optical EXIF metadata (`FNumber`, `ExposureTime`, `ISO`, `FocalLength`, `Make`, `Model`, `DateTimeOriginal`, `GPS`).
- **Root Cause**: Direct quantization without dithering, and `MediaStoreRepository` only wrote `TAG_USER_COMMENT` / `TAG_IMAGE_DESCRIPTION` / `TAG_SOFTWARE`.
- **Solution**: Add 1-LSB triangular-PDF (TPDF) anti-banding dithering in `STILL_FRAGMENT_SHADER` and `CpuBurnInProcessor`. Extract full optical camera EXIF via `BitmapImageAdapter.extractOpticalExif` and preserve every available tag in `MediaStoreRepository.saveBurnedInJpeg` alongside preset/ISP/HL-Safe notes.
- **Acceptance Criteria**:
  - Output stays clamped cleanly within `[0, 1]` with `<= 1/255` dither amplitude.
  - Optical EXIF fields persist into saved JPEG attributes.

## OPT-007 — Skin-Tone Protection Guard, Highlight Roll-Off Taste Extraction & Gamut-Safe 3D LUT Calibration
- **Optical Problem**: Stylized edits and taste matching can shift human skin tones unnaturally orange/green, and sparse Before/After LUTs can produce broken black/white corners or non-monotonic neutral ramps.
- **Root Cause**: No skin protection mask in HSL/saturation grading, no highlight compression estimator in `MultiPhotoTasteExtractor`, and unanchored extreme neutral corners in `BeforeAfterLutCalibrator`.
- **Solution**: Add `skinProtection` (`0..1`, default `0.35`) with matching CPU/GLSL smooth elliptical skin-tone mask moderating aggressive HSL/sat/tint shifts on skin while leaving backgrounds fully graded. Extract `highlightRolloff` and `bloom` cues in `MultiPhotoTasteExtractor`. Softly anchor `(0,0,0)` / `(1,1,1)` and enforce neutral gray diagonal monotonicity in `BeforeAfterLutCalibrator`.
- **Acceptance Criteria**:
  - Skin protection keeps skin hue/saturation closer to input while blue sky shifts fully.
  - Calibrated 3D LUTs stay monotonic along the neutral diagonal.

## OPT-008 — GitHub Actions CI/CD, GitHub Repo Creation & Live Green Build
- **Problem**: Users need automated builds, unit tests, lint checks, and downloadable debug/release APKs every time changes are pushed to GitHub.
- **Solution**:
  - Add `lint` config and optional env-var release `signingConfigs` in `app/build.gradle.kts`.
  - Add `.github/workflows/android-ci.yml` (runs `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleRelease`, uploads APK/test/lint artifacts) and `.github/workflows/android-release.yml` (tag-triggered release with optional `KEYSTORE_BASE64` signing + auto-generated release notes).
  - Create GitHub repository `paramveer665/VeryInterestingCamera`, push `main`, create & close tracked GitHub Issues for `OPT-001..OPT-008`, and watch the live `Android CI` workflow turn green.
- **Acceptance Criteria**:
  - All offline checks (`K2JVMCompiler`, JUnit 4, `aapt2`, WebGL2 shaders) pass cleanly.
  - Live GitHub Actions `Android CI` run completes with `conclusion: success` and uploads APK artifacts.
