# WaterTick

**English** | [简体中文](README.zh-CN.md)

> **工位电脑全屏提醒喝水，手机自动跳过；下班电脑关了，手机接手。**
> **Full-screen hydration reminders on your work PC; your phone skips automatically.**

**免费开源 · 无广告 · 无账号 · 数据只在本机和你的网盘 · 不配置同步也能完整使用**

[Official website](https://yangwa-85.github.io/watertick/) · [Download](https://github.com/yangwa-85/watertick/releases/latest) · [User guide (中文)](https://github.com/yangwa-85/watertick/blob/main/%E4%BD%BF%E7%94%A8%E6%95%99%E7%A8%8B.md)

<img src="docs/assets/shot-home.png" width="240" alt="WaterTick home screen: today's water level, progress and next reminder"> <img src="docs/assets/shot-desktop.png" width="600" alt="WaterTick desktop app: sidebar navigation, today's water level, pacing chart and today's log">

## Overview

WaterTick is a free, open-source hydration reminder for **Android, Windows, macOS and Linux**, built with Kotlin Multiplatform and Compose Multiplatform. When you are at your desk, your work PC reminds you in full screen and your phone skips the same round; when the PC is off, your phone takes over.

No ads, no account, no server of ours: records stay in on-device SQLite, and sync through **your own WebDAV storage** (Nutstore by default) is optional and end-to-end encrypted with AES-256-GCM. **The app works fully without configuring sync.**

<details>
<summary>简体中文简介</summary>

WaterTick 是一款免费开源的多端喝水提醒与记录应用，使用 Kotlin Multiplatform 与 Compose Multiplatform 构建，支持 Android、Windows，并提供 macOS 与 Linux 的预览构建。工位上电脑先全屏提醒，手机自动跳过；电脑关了，手机接手。

免费开源、无广告、无账号、没有服务器；记录保存在本机 SQLite，可选通过你自己的 WebDAV 网盘（默认坚果云）做端到端加密同步。**不配置同步也能完整使用。**

</details>

## Features

**Reminders**

- Four modes: interval, schedule, progress and fixed time.
- Active hours and weekdays, plus three independent quiet options: stop after reaching the goal, 20 minutes of silence after a drink, and a configurable lunch break.
- Notification quick-record buttons (1–3 buttons, default 100/200/300 ml) that write to the database without opening the app.
- Android scheduling through `AlarmManager`, with exact/inexact fallback and automatic rescheduling after reboot, time or timezone changes, and app updates.

**Tracking**

- Daily goal, beverage types and common volumes, remembered defaults.
- Day / week / month history with real records, range paging, bar charts, a calendar view and streak counts.
- Add, edit, delete and undo records; back-fill any past date.
- Five switchable themes, per-theme accent colors (11 presets plus custom hex), and light / dark / follow-system appearance.

**Desktop**

- Same UI and settings as the phone, adapted for mouse and larger screens.
- Closing the window keeps the app in the system tray and keeps reminding; the tray menu can record a drink directly.
- Single-instance behavior; portable builds for Windows, macOS and Linux with a bundled Java runtime.

**Data**

- Room KMP + SQLite for records, goals, reminder rules and preferences.
- Local JSON backup: copy everything to the clipboard and merge it back on another install.
- Optional multi-device sync with cross-device reminder deduplication and a merge/conflict notice.

## Platform status

| Platform | Status |
| --- | --- |
| Android 8.0+ (API 26) | Released and tested |
| Windows 10/11 x64 | Released and tested |
| macOS (Apple Silicon) | Preview build from CI, not fully device-tested |
| Linux x64 | Preview build from CI (needs GTK3), not fully device-tested |
| iOS | Not supported |

The macOS and Linux builds are produced by CI from the same JVM desktop target. They come unsigned and without full runtime testing, so treat them as previews and report issues.

## Download

Grab the latest build from [GitHub Releases](https://github.com/yangwa-85/watertick/releases/latest):

- **`WaterTick-*-android.apk`** — install directly; installing over an older version keeps your data.
- **`WaterTick-*-windows.zip`** — unzip and run `WaterTick.exe`; includes a Java runtime, no installation needed.
- **`WaterTick-*-macos.zip`** — unzip and move `WaterTick.app` to Applications. The app is unsigned, so open it with right-click → Open the first time. Built for Apple Silicon.
- **`WaterTick-*-linux.zip`** — unzip and run `WaterTick/bin/WaterTick`; requires GTK3.

> **macOS preview cadence**: the macOS build is produced on demand and can lag one or two releases. If the latest release has no `macos.zip`, use the most recent release that includes one — the version shown in the app's About page belongs to that build, and replacing the app keeps your data.

Releases are tag-driven: pushing a `v*` tag publishes the Android, Windows and Linux builds; the macOS preview is built on demand from the `macOS asset` workflow and appended to the same release. Ordinary pushes to `main` do not run CI — builds only happen for tags or manual runs.

## Build from source

The repository ships a local toolchain under `.tools/` (JDK 17, Android SDK 35, Gradle cache) which is not committed. The wrapper scripts set `JAVA_HOME`, `ANDROID_HOME` and `GRADLE_USER_HOME` for you.

```powershell
./run-desktop.ps1                     # run the Windows app from source
./build-android.ps1                   # debug APK
./build-desktop.ps1                   # Windows installer + portable build
./build-desktop.ps1 -SkipInstaller    # portable build only
```

- Android APK output: `composeApp/build/outputs/apk/debug/composeApp-debug.apk`.
- The project must live on an ASCII-only path: `jpackage` reads argfiles as GBK and fails on non-ASCII paths. `build-desktop.ps1` checks this.

Direct Gradle tasks:

```powershell
./gradlew.bat :composeApp:assembleDebug
./gradlew.bat :composeApp:run
./gradlew.bat :composeApp:createDistributable
./gradlew.bat :composeApp:packageDistributionForCurrentOS
```

## Sync (optional)

1. Create an app password in your WebDAV provider (Nutstore: Account → Security → Third-party apps).
2. Create a folder (default `HeShui`) in the cloud drive.
3. Enter the server address, account, app password and a sync password (6+ characters) on every device.

Records are encrypted on-device before upload, so the storage provider only sees ciphertext. Any WebDAV service works, not just Nutstore.

## Project layout

```text
composeApp/src/commonMain/   shared UI, Room data layer, reminders, sync
composeApp/src/androidMain/  activity, AlarmManager, notifications, widgets
composeApp/src/desktopMain/  entry point, tray, single instance, overlay window
docs/                        official website (published via GitHub Pages)
.github/workflows/           build on push, release on v* tags
```

## Documentation

Design and product documents are in Chinese:

- [`使用教程.md`](使用教程.md) — end-user guide.
- [`技术方案.md`](技术方案.md) — architecture and sync protocol.
- [`功能与UI设计.md`](功能与UI设计.md) — features, screens and interaction rules.
- [`需求.md`](需求.md) — original requirements.

## Contributing

Issues and pull requests are welcome. Please keep the existing Chinese UI copy consistent, run `./build-android.ps1` and `./run-desktop.ps1` before opening a PR, and do not commit build outputs, `.tools/`, `dist/` or signing material beyond the shared debug keystore. See [AGENTS.md](AGENTS.md) for repository conventions.

## License

WaterTick is free software licensed under the **GNU General Public License v3.0 (GPL-3.0-only)**. See [LICENSE](LICENSE) for the full text.

Copyright (C) 2026 WaterTick contributors.

You may use, study, modify and redistribute the code, including commercially, as long as derivative works are distributed under the same license and their source is made available. The binaries in GitHub Releases are a convenience build; the source is the authoritative version.
