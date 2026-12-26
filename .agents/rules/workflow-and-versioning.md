---
trigger: always_on
---

# Workflow, Branching & Versioning Rules

## 1. One Branch Per Request
Never stack unrelated requests onto an existing branch. Before making edits for a new user request, create a fresh branch from the latest default branch (`feat/very-interesting-camera` while GitHub policy blocks direct pushes to `main`):

- **New features** → `feat/<short-kebab-slug>` (e.g. `feat/front-cam-thumb-fix`, `feat/pro-manual-iso`)
- **Bug fixes** → `bug/<short-kebab-slug>` (e.g. `bug/thumb-orientation`, `bug/dial-jitter`)
- **CI/CD, deployment & release automation** → `cicd/<short-kebab-slug>` (e.g. `cicd/live-sync-tuning`, `cicd/release-signing`)

Consolidate **all** commits for that single request onto its branch, and **always push every `feat/*` and `bug/*` branch to `origin` after committing** (do not leave it local-only) so GitHub Actions automatically builds and publishes a **Debug Branch OTA** (`assets/debug/`). Only merge or push into `feat/very-interesting-camera` when the user asks to release or merge.

## 2. Proper App Versioning (SemVer)
Update the fallback `APP_VERSION_NAME` in `app/build.gradle.kts` (`line 7`) before committing (one SemVer bump per branch/request):

| Change Type | Branch Prefix | Version Bump | Example (`1.0.0` →) | Effect in CI (`assets/releases/latest.json`) |
| :--- | :--- | :--- | :--- | :--- |
| Bug fix (native) | `bug/*` | **PATCH** (`x.y.Z`) | `1.0.1` | `majorNativeUpdate: true` if `versionName` changes |
| New feature | `feat/*` | **MINOR** (`x.Y.0`) | `1.1.0` | `majorNativeUpdate: true`, monotonic `versionCode++` |
| Breaking / major native overhaul | `feat/*` | **MAJOR** (`X.0.0`) | `2.0.0` | `majorNativeUpdate: true`, bump `minNativeVersionCode` if required |
| CI/CD / live-config-only tweak | `cicd/*` | Keep `versionName` unchanged | `1.0.0` | Bumps `assets/live/config.json` `configVersion++`; `majorNativeUpdate: false` |

- Never manually hardcode `versionCode` in `app/build.gradle.kts`; CI resolves a monotonic `APP_VERSION_CODE` automatically from `assets/releases/latest.json` and `GITHUB_RUN_NUMBER`.
- Note: Changing `versionName` in `app/build.gradle.kts` triggers `majorNativeUpdate: true` in `android-ci.yml`, prompting users to install the new APK. For tiny tuning/preset/flag tweaks that should apply silently with zero popup, edit `assets/live/config.json` instead of bumping `versionName`.

## 3. Codebase Guardrails
- **Architecture first**: Activate the `vicam-architecture` skill before exploring files broadly to jump straight to the right module.
- **API 26 safety (`minSdk = 26`)**: Guard API 27+/29+/33+ calls (e.g. `VibrationEffect.EFFECT_*` under `SDK_INT >= Q`, API 27 XML attrs in `values-v27/`) so `lintDebug` passes.
- **Keep core modules pure Kotlin**: `model`, `color`, `data` (except `MediaStoreRepository`), `gl/ShaderSources.kt`, `audio/TactileSoundSynthesizer.kt`, `update/OtaUpdateManager.kt`, `update/DebugBranchOtaManager.kt`, and `update/LiveConfigSyncManager.kt` must stay free of Compose/Maven dependencies so offline JVM tests run.
- **Never break shader constants**: Keep `const val CAMERA_FRAGMENT_SHADER` and `STILL_FRAGMENT_SHADER` intact in `ShaderSources.kt`.
- **CI loop prevention**: Keep `assets/releases/**`, `assets/live/**`, and `assets/debug/**` in `paths-ignore` inside `.github/workflows/android-ci.yml`.
- **Debug vs Release OTA channels**: Every `bug/*` and `feat/*` push automatically publishes `assets/debug/latest.json` + `assets/debug/VeryInterestingCamera-debug.apk` (`com.veryinterestingcam.app.debug`, **VI·Cam Debug**) for merge-free OTA testing via the debug-only **VER** screen. Only merge into `feat/very-interesting-camera` to roll out the Release OTA (`com.veryinterestingcam.app`).
- **Brand & License**: Keep app name **VeryInteresting Camera**, package `com.veryinterestingcam.app`, and **MITNC** license (`LICENSE`).
