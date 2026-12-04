# 喝水时刻 WaterTick

[English](README.md) | **简体中文**

> **手机、电脑与 Mac/Linux 多端喝水提醒，同一轮只响一次。**
> **Hydration reminders that follow you between phone and desktop.**

[官网](https://yangwa-85.github.io/watertick/) · [下载最新版](https://github.com/yangwa-85/watertick/releases/latest) · [使用教程](使用教程.md)

<img src="docs/assets/shot-home.png" width="240" alt="喝水时刻首页：今日水位、完成度与下次提醒"> <img src="docs/assets/shot-desktop.png" width="600" alt="喝水时刻电脑版：左侧导航、今日水位、饮水节奏与今日流水">

## 简介

喝水时刻是一款开源的多端喝水提醒与记录应用，使用 Kotlin Multiplatform 与 Compose Multiplatform 构建，支持 **Android、Windows**，并提供 **macOS 与 Linux** 的预览构建。它把提醒放在你正在使用的设备上：工位上电脑先提醒，手机自动跳过；电脑关了，手机接手。

记录保存在本机 SQLite，可选通过你自己的 WebDAV 网盘（默认坚果云）做端到端加密同步。公司电脑、家里电脑、手机可以共用一份记录。没有账号体系，没有服务器，免费无广告。

<details>
<summary>English overview</summary>

WaterTick is an open-source hydration tracker for Android, Windows, macOS and Linux, built with Kotlin Multiplatform and Compose Multiplatform. It puts the reminder on the device you are actually using: the office PC speaks up first, so your phone stays quiet; when the PC is shut down, the phone takes over.

Records live in on-device SQLite and can optionally sync across your phones and computers through your own WebDAV storage (Nutstore by default), encrypted end-to-end with AES-256-GCM. No account with us, no server of ours, no ads.

</details>

## 功能

**提醒**

- 四种模式：间隔、计划、进度、定时。
- 生效时段与适用星期；三项独立免打扰：达标停止、饮水后静音 20 分钟、午休免打扰。
- 通知一键记录按钮（1–3 个，默认 100/200/300 ml），不打开 App 也能写库。
- Android 通过 `AlarmManager` 调度，支持精确/近似闹钟，并在开机、改时间、时区变化和应用升级后自动重排。

**记录**

- 每日目标、饮品类型与常用容量，自动记住上次选择。
- 日 / 周 / 月历史视图读取真实记录，支持区间翻页、柱状图、月历与达标天数。
- 新增、编辑、删除、撤销，支持任意历史日期补录。
- 五套可切换主题与独立应用颜色（11 个预设 + 自定义十六进制），支持浅色 / 深色 / 跟随系统。

**电脑端**

- 与手机同一套界面和设置，针对鼠标和大屏适配。
- 关闭窗口收进系统托盘继续提醒，托盘菜单可直接记一杯。
- 单实例运行；Windows、macOS、Linux 均提供自带 Java 运行环境的便携版。

**数据**

- Room KMP + SQLite 保存记录、目标、提醒规则和偏好。
- 本机 JSON 备份：复制到剪贴板，换机后合并恢复。
- 可选多设备同步，支持跨设备提醒去重与合并冲突提示。

## 平台支持

| 平台 | 状态 |
| --- | --- |
| Android 8.0+（API 26） | 已发布并验证 |
| Windows 10/11 x64 | 已发布并验证 |
| macOS（Apple Silicon） | CI 构建的预览版，未做完整真机验证 |
| Linux x64 | CI 构建的预览版（需要 GTK3），未做完整真机验证 |
| iOS | 暂不支持 |

macOS 和 Linux 版由 CI 用同一套 Compose JVM 桌面目标构建，未签名、未做完整运行验证，按预览版对待，有问题欢迎反馈。

## 下载

从 [GitHub Releases](https://github.com/yangwa-85/watertick/releases/latest) 获取最新版本：

- **`WaterTick-*-android.apk`**：直接安装，覆盖旧版即可保留数据。
- **`WaterTick-*-windows.zip`**：解压后双击 `WaterTick.exe`，自带 Java 运行环境，无需安装。
- **`WaterTick-*-macos.zip`**：解压得到 `WaterTick.app`，拖进「应用程序」。未签名，首次打开请右键 → 打开；构建为 Apple Silicon 版本。
- **`WaterTick-*-linux.zip`**：解压后运行 `WaterTick/bin/WaterTick`，需要系统已安装 GTK3。

> **macOS 预览版节奏**：macOS 包按需构建，可能比最新版本晚一两个版本。如果最新 Release 里还没有 `macos.zip`，到最近一个包含 macOS 包的 Release 下载即可；「关于」页显示的版本号以那个包为准，替换应用不会影响数据。

发版由 tag 驱动：推送 `v*` 标签会发布 Android、Windows 和 Linux 的产物；macOS 预览版按需通过 `macOS asset` 工作流构建并追加到同一个 Release。普通提交到 `main` 不会触发 CI，只有 tag 或手动触发才会构建，以节省构建额度。

## 从源码构建

项目内 `.tools/` 已包含 JDK 17、Android SDK 35 和 Gradle 缓存（不入库）。脚本会自动设置 `JAVA_HOME`、`ANDROID_HOME` 和 `GRADLE_USER_HOME`。

```powershell
./run-desktop.ps1                     # 运行 Windows 端
./build-android.ps1                   # 构建 debug APK
./build-desktop.ps1                   # Windows 安装包 + 便携目录
./build-desktop.ps1 -SkipInstaller    # 只更新便携目录
```

- APK 输出：`composeApp/build/outputs/apk/debug/composeApp-debug.apk`。
- 工程必须放在纯 ASCII 路径下，`jpackage` 会把 argfile 按 GBK 解析，中文路径会导致打包失败；`build-desktop.ps1` 会提前检查。

也可以直接用 Gradle 任务：

```powershell
./gradlew.bat :composeApp:assembleDebug
./gradlew.bat :composeApp:run
./gradlew.bat :composeApp:createDistributable
./gradlew.bat :composeApp:packageDistributionForCurrentOS
```

## 云同步（可选）

1. 在网盘生成应用密码（坚果云：账户信息 → 安全选项 → 第三方应用管理）。
2. 在云盘新建一个文件夹（默认 `HeShui`）。
3. 每台设备填写同一个服务器地址、账号、应用密码和同步密码（至少 6 位）。

记录先在本机加密再上传，网盘只能看到密文。任何支持 WebDAV 的存储都能用，不限于坚果云。

## 目录结构

```text
composeApp/src/commonMain/   共享 UI、Room 数据层、提醒与同步
composeApp/src/androidMain/  Activity、AlarmManager、通知、小组件
composeApp/src/desktopMain/  入口、托盘、单实例、提醒浮层
docs/                        官网（通过 GitHub Pages 发布）
.github/workflows/           提交构建、tag 发版
```

## 设计资料

- [`使用教程.md`](使用教程.md)：面向使用者的完整教程。
- [`技术方案.md`](技术方案.md)：架构与同步协议。
- [`功能与UI设计.md`](功能与UI设计.md)：功能、页面和交互规范。
- [`需求.md`](需求.md)：原始需求。

## 参与贡献

欢迎提交 Issue 和 Pull Request。界面文案保持中文一致；提交前请至少跑通 `./build-android.ps1` 与 `./run-desktop.ps1`；不要入库构建产物、`.tools/`、`dist/`，以及除共享 debug keystore 之外的签名材料。仓库约定见 [AGENTS.md](AGENTS.md)。

## 开源许可

WaterTick 是基于 **GNU 通用公共许可证第 3 版（GPL-3.0-only）** 发布的自由软件，完整条款见 [LICENSE](LICENSE)。

你可以使用、研究、修改和再分发代码，包括用于商业用途，但衍生作品必须以同一许可证发布并提供源码。GitHub Releases 里的二进制只是为了方便普通用户，源码才是权威版本。
