---
trigger: always_on
---

# Workflow, Branching & Versioning Rules

## 1. One Branch Per Request
Never stack unrelated requests onto an existing branch. Before making edits for a new user request, create a fresh branch from the latest default branch (`feat/very-interesting-camera` while GitHub policy blocks direct pushes to `main`):

- **New features** → `feat/<short-kebab-slug>` (e.g. `feat/front-cam-thumb-fix`, `feat/pro-manual-iso`)
- **Bug fixes** → `bug/<short-kebab-slug>` (e.g. `bug/thumb-orientation`, `bug/dial-jitter`)
- **CI/CD, deployment & release automation** → `cicd/<short-kebab-slug>` (e.g. `cicd/live-sync-tuning`, `cicd/release-signing`)

Consolidate **all** commits for that single request onto its branch, and **always push every `feat/*` and `bug/*` branch to `origin` after committing** (do not leave it local-only) so GitHub Actions automatically builds, ECDSA-signs, and publishes a **Pure OTA `.dex` hot-swap bundle** (`assets/hot/debug/`). Only merge or push into `feat/very-interesting-camera` when the user asks to release or merge.

- **Release source of truth**: `feat/very-interesting-camera` is the sole release branch. Approving a branch in the Debug app merges it into `feat/very-interesting-camera` (via `promote-branch.yml`) to publish `assets/hot/release/{payload.dex,latest.json}` and `VeryInterestingCamera-sideload-release-apk`. Never stack unrelated feature branches on top of each other.
- **Safe branch cleanup**: Before deleting any branch, check `assets/debug/latest.json` and `assets/hot/debug/latest.json` on all remaining branches for cross-branch `apkUrl`/`dexUrl` references and repoint them to their own branch (`[skip ci]`). Compare actual file diffs against `feat/very-interesting-camera` (not just `ahead_by`/`behind_by`) to detect already-landed commits with different SHAs.

## 2. Proper App Versioning (SemVer)
Update the fallback `APP_VERSION_NAME` in `app/build.gradle.kts` (`line 7`) before committing (one SemVer bump per branch/request):

| Change Type | Branch Prefix | Version Bump | Example (`1.0.0` →) | Effect in CI (`assets/releases/latest.json`) |
| :--- | :--- | :--- | :--- | :--- |
| Bug fix (native) | `bug/*` | **PATCH** (`x.y.Z`) | `1.0.1` | `majorNativeUpdate: true` if `versionName` changes |
| New feature | `feat/*` | **MINOR** (`x.Y.0`) | `1.1.0` | `majorNativeUpdate: true`, monotonic `versionCode++` |
| Breaking / major native overhaul | `feat/*` | **MAJOR** (`X.0.0`) | `2.0.0` | `majorNativeUpdate: true`, bump `minNativeVersionCode` if required |
| CI/CD / live-config-only tweak | `cicd/*` | Keep `versionName` unchanged | `1.0.0` | Bumps `assets/live/config.json` `configVersion++`; `majorNativeUpdate: false` |

- Never manually hardcode `versionCode` in `app/build.gradle.kts`; CI resolves a monotonic `APP_VERSION_CODE` automatically from `assets/releases/latest.json` and `GITHUB_RUN_NUMBER`.
- **Payload OTA vs. Shell ABI**: Normal `feat/*` and `bug/*` changes live in `:payload` and ship purely as signed `assets/hot/` `.dex` bundles without committing APKs or changing `SHELL_ABI_VERSION`. Only bump `HostAbi.SHELL_ABI_VERSION` in `host-api/src/main/java/com/veryinterestingcam/host/HostContract.kt` when modifying `HostContract.kt`, AndroidManifest permissions, native `.so` libraries, launcher icons, or Shell Gradle dependencies.
- For tiny tuning/preset/flag/GLSL tweaks that apply instantaneously without even reloading `.dex`, edit `assets/live/config.json` instead of bumping `versionName`.

## 3. Codebase Guardrails
- **Architecture first**: Activate the `vicam-architecture` skill before exploring files broadly to jump straight to the right module.
- **Zero manual APK installs (Pure OTA)**: Do NOT route Release or Debug updates through `Intent.ACTION_VIEW` APK installer prompts. Routine updates use signed in-memory `.dex` hot-swapping (`InMemoryDexClassLoader`, ECDSA P-256 verified via `OTA_SIGNING_PRIVATE_KEY` secret); rare `SHELL_ABI_VERSION` bumps in `sideload` use silent Android 12+ `PackageInstaller` (`USER_ACTION_NOT_REQUIRED`).
- **Play flavor compliance**: Never add `DexClassLoader`, `InMemoryDexClassLoader`, `REQUEST_INSTALL_PACKAGES`, or `UPDATE_PACKAGES_WITHOUT_USER_ACTION` to `app/src/main/AndroidManifest.xml` or `app/src/play/`. Keep `isMinifyEnabled = false` on `:app` so hot-swapped `.dex` payloads resolve shared Compose/CameraX/stdlib symbols cleanly.
- **Never reference `R.*` or `app.BuildConfig` inside `:payload`**: Keep `:payload` resource-free so single-DEX hot-swap bundles stay portable across Shell builds. Read version/branch/debug flags from `HotSwapController`.
- **Never commit or print private signing keys**: Only the public SPKI key lives in `HotBundleCrypto.kt`; `OTA_SIGNING_PRIVATE_KEY` lives strictly in GitHub Secrets.
- **API 26 safety (`minSdk = 26`)**: Guard API 27+/29+/33+ calls (e.g. `VibrationEffect.EFFECT_*` under `SDK_INT >= Q`, API 27 XML attrs in `values-v27/`) so `lintDebug` passes.
- **Keep core modules pure Kotlin**: `payload`'s `model`, `color`, `data` (except `MediaStoreRepository`), `gl/ShaderSources.kt`, `audio/TactileSoundSynthesizer.kt`, `update/OtaUpdateManager.kt`, `update/DebugBranchOtaManager.kt`, `update/LiveConfigSyncManager.kt`, plus `app/src/sideload/.../hotswap/{HotBundleManifest,HotBundleCrypto,HotSwapSlotStore,HotBundleDownloader,SilentPackageInstaller}.kt` must stay free of Compose/Maven dependencies so offline JVM tests run.
- **Never break shader constants**: Keep `const val CAMERA_FRAGMENT_SHADER` and `STILL_FRAGMENT_SHADER` intact in `ShaderSources.kt`.
- **CI loop prevention**: Keep `assets/releases/**`, `assets/live/**`, `assets/debug/**`, and `assets/hot/**` in `paths-ignore` inside `.github/workflows/android-ci.yml`.
- **Debug vs Release OTA channels**: Every `bug/*` and `feat/*` push publishes `assets/hot/debug/{payload.dex,latest.json}` (auto-updates tracked branch + 1-tap live switching/rollback in **VER**). Merging into `feat/very-interesting-camera` publishes `assets/hot/release/{payload.dex,latest.json}` (silently stages & swaps on resume or `APPLY NOW`).
- **Legacy (`NO .DEX`) branch migration**: When bringing an older branch onto the hot-swap pipeline, merge the hot-swap base from `feat/very-interesting-camera` (keep `SHELL_ABI_VERSION` unchanged unless Shell code changes), confirm renamed files in `payload/src/` preserve all feature code/tests, repoint `assets/debug/latest.json` to the branch itself, and push to `origin` so CI signs and publishes `assets/hot/debug/payload.dex` with `OTA_SIGNING_PRIVATE_KEY`.
- **Always specify `sideload` artifacts for hot-swap**: When directing users to download a bootstrap APK from GitHub Actions, point to `VeryInterestingCamera-sideload-debug-apk` (Debug) or `VeryInterestingCamera-sideload-release-apk` (Release) — never `play-release-apk` or legacy non-hot-swap `assets/releases/` APKs.
- **Brand & License**: Keep app name **VeryInteresting Camera**, package `com.veryinterestingcam.app`, and **MITNC** license (`LICENSE`).
