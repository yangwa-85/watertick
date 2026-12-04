# AGENTS.md

Guidance for AI agents and contributors working in this repository.

## Project

WaterTick (喝水时刻) — a cross-platform drinking-water reminder and tracking app built with
Kotlin Multiplatform and Compose Multiplatform. Targets Android and Windows/macOS/Linux desktop
from a shared UI and data layer; macOS and Linux currently ship as CI-built previews.

- Android application id: `io.github.yangwa85.watertick`
- Desktop package name: `WaterTick`, main class `io.github.yangwa85.watertick.MainKt`
- Version: `versionName` / `versionCode` in `composeApp/build.gradle.kts`
- Stack: Kotlin, Compose Multiplatform, Room KMP (SQLite), Kotlin coroutines, WebDAV sync
  (AES-256-GCM end-to-end encryption)

## Repository layout

```
composeApp/
  src/commonMain/kotlin/io/github/yangwa85/watertick/
    App.kt, TodayScreen.kt, RecordScreen.kt, HistoryScreen.kt, ...   UI and screens
    data/      Room entities, DAOs, repository, backup codec
    reminder/  reminder planning, settings, platform abstraction
    sync/      WebDAV sync engine, crypto, HTTP, preferences
  src/androidMain/kotlin/...   Activity, AlarmManager scheduling, notifications, widgets
  src/desktopMain/kotlin/...   desktop entry point, tray, single instance, overlay window
.github/workflows/release.yml  CI: build on every push, release on v* tags
build-android.ps1              build debug APK
build-desktop.ps1              package Windows installer / portable build
run-desktop.ps1                run the desktop app from source
```

Design and product documents (Chinese): `需求.md`, `技术方案.md`, `功能与UI设计.md`,
`使用教程.md`. Read the relevant one before changing behavior or UI.

## Build and run

JDK 17, Android SDK 35 and the Gradle cache live in `.tools/` (not committed). The wrapper
scripts set `JAVA_HOME`, `ANDROID_HOME` and `GRADLE_USER_HOME` for you; do not rely on a
system-wide JDK.

```powershell
./run-desktop.ps1          # run desktop app
./build-android.ps1        # debug APK -> composeApp/build/outputs/apk/debug/
./build-desktop.ps1        # installer + dist/WaterTick-win-x64 portable build
./build-desktop.ps1 -SkipInstaller   # portable build only, faster iteration
```

Direct Gradle tasks: `./gradlew.bat :composeApp:assembleDebug`,
`:composeApp:run`, `:composeApp:createDistributable`,
`:composeApp:packageDistributionForCurrentOS`.

The project must live on an ASCII-only path: `jpackage` reads argfiles as GBK and fails on
non-ASCII paths. `build-desktop.ps1` enforces this.

## Architecture rules

- Keep shared behavior in `commonMain`; `androidMain` and `desktopMain` hold only
  platform-specific implementations behind the `expect`/`actual` interfaces already in place
  (database factory, reminder scheduling, notifications, sync crypto/HTTP, app links,
  window visibility, theme preferences).
- All persistent state goes through Room KMP (`data/`): records, daily goal, reminder rules and
  preferences are stored locally and must survive app restarts and upgrades.
- Reminder changes must reschedule platform alarms (Android `AlarmManager` incl. exact/inexact
  fallback, boot/time-change/timezone/upgrade rescheduling; desktop tray reminders).
- Sync data must stay end-to-end encrypted; never log plaintext records or credentials.
- UI text is Chinese; keep terminology consistent with existing screens and the design docs.
- Desktop closes to the tray and keeps reminding. Preserve single-instance behavior.

## Conventions

- Increment `versionCode` and update `versionName` for user-visible releases; CI reads
  `versionName` from `composeApp/build.gradle.kts` to name artifacts.
- Bump only the patch digit for routine releases (e.g. `1.2.0` → `1.2.1`). Reserve the minor digit
  for incompatible changes or a grouped set of major features, and the major digit for a rewrite.
  `versionCode` still increases by one on every published build.
- Never tag or publish a release for a small or routine change on your own. Implement, build and
  verify first, then summarize the change and wait for the repository owner's explicit approval
  before bumping the version, creating a `v*` tag or pushing it. Batch small fixes into one release.
- Releases are tag-driven: pushing a `v*` tag publishes the Android, Windows and Linux builds.
  Ordinary pushes to `main` do not trigger CI; verify locally (`build-android.ps1`,
  `build-desktop.ps1`) before tagging to save build minutes.
- macOS is a preview and is built on demand, not on every tag: run the `macOS asset` workflow
  (`.github/workflows/release-macos.yml`) with the release tag to append
  `WaterTick-<version>-macos.zip` to that release. Batch macOS builds across several versions or
  ship them when desktop behavior changes; reusing an existing tag does not bump versions.
- If a release ships without macOS, say so in the release notes; the macOS asset can be appended
  to the same release later once its build finishes.
- Release notes are bilingual: Chinese first, then an English section covering the same changes.
- Comments and documentation are written in Chinese, matching the existing codebase.
- The project is licensed under **GPL-3.0-only** (`LICENSE`). Keep derivative distributions under the same
  license and do not change the license without the repository owner's explicit approval.
- Do not commit build outputs, `.tools/`, `dist/`, logs or IDE files — see `.gitignore`.
- `signing/debug.keystore` is the shared debug keystore so debug APKs can be installed over
  each other. Never add release keystores, passwords or tokens to the repository.

## Git commit identity and privacy

- Commits must use the identity from this repository's local git config
  (`user.name` / `user.email` in `.git/config`), matching the authorship of existing commits.
- Do not use the operating system global git config, or credentials/identities from another
  machine or another project.
- Do not override the author via `--author`, `GIT_AUTHOR_*` / `GIT_COMMITTER_*` environment
  variables, or `git -c user.*`.
- After cloning on a new machine, check `git config --local user.name` and
  `git config --local user.email` first. If missing, derive them from the repository's existing
  commits and write them to the local config. If that is not possible, ask the repository owner
  before committing; never silently fall back to global config.
- This is a public open-source project. Commit messages, code, docs, configs, samples and logs
  must not contain other people's account names, email addresses, internal hostnames, private
  repository URLs, proxy endpoints or other private environment details. Treat everything
  committed as publicly visible.
