# VeryInteresting Camera — Agent Quick Index

- **Mandatory Workflow & Versioning**: See `.agents/rules/workflow-and-versioning.md` (one branch per request: `feat/*`, `bug/*`, `cicd/*`; SemVer bumps in `app/build.gradle.kts`).
- **Codebase Map**: Load the `vicam-architecture` skill (`.agents/skills/vicam-architecture/SKILL.md`) before searching broadly — it contains the full file routing table, pipelines, and offline test commands.
- **Debug Branch OTA (Auto-Push Every Branch)**: Always push every `feat/*` and `bug/*` branch to `origin` after committing (without waiting to be asked) so GitHub Actions publishes `assets/debug/VeryInterestingCamera-debug.apk` + `assets/debug/latest.json`. The side-by-side **VI·Cam Debug** app (`com.veryinterestingcam.app.debug`) discovers all `bug/*` & `feat/*` branches via its debug-only **VER** (`DebugVersionScreen`) page so changes can be OTA-tested before merging into `feat/very-interesting-camera`.
