package io.github.yangwa85.watertick

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 桌面端开机自启动：
 * - Windows：HKCU\...\Run（当前用户，无需管理员权限）
 * - macOS：用户 LaunchAgents 目录下的 plist
 * - Linux：用户 autostart 目录下的 desktop 文件
 *
 * 自启动命令统一带 --autostart 参数，应用启动时据此直接进托盘、不弹窗口。
 */
actual object AutoStart {
    private const val APP_NAME = "WaterTick"
    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val MAC_LABEL = "io.github.yangwa85.watertick"
    private const val REG_TIMEOUT_SECONDS = 5

    /**
     * 只有 jpackage 启动器才会写入这个属性。
     * 便携版目录里的 WaterTick.exe 一样会设置，与是否安装无关；
     * 开发模式（gradlew run / java -cp）下为空。
     */
    private fun appPath(): String? =
        System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }

    private enum class Os { WINDOWS, MACOS, LINUX, OTHER }

    private val os: Os
        get() = System.getProperty("os.name").lowercase().let { name ->
            when {
                name.contains("win") -> Os.WINDOWS
                name.contains("mac") || name.contains("darwin") -> Os.MACOS
                name.contains("nux") || name.contains("nix") -> Os.LINUX
                else -> Os.OTHER
            }
        }

    private fun launchAgentFile(): File =
        File(System.getProperty("user.home"), "Library/LaunchAgents/$MAC_LABEL.plist")

    private fun autostartDesktopFile(): File =
        File(System.getProperty("user.home"), ".config/autostart/watertick.desktop")

    actual fun isSupported(): Boolean =
        os != Os.OTHER && appPath() != null

    actual fun platformLabel(): String = when (os) {
        Os.WINDOWS -> "Windows 登录时"
        Os.MACOS -> "macOS 登录时"
        Os.LINUX -> "桌面环境启动时"
        Os.OTHER -> ""
    }

    actual fun isEnabled(): Boolean {
        if (appPath() == null) return false
        return when (os) {
            Os.WINDOWS -> reg("query", RUN_KEY, "/v", APP_NAME).first == 0
            Os.MACOS -> launchAgentFile().isFile
            Os.LINUX -> autostartDesktopFile().isFile
            Os.OTHER -> false
        }
    }

    actual fun setEnabled(enabled: Boolean): AutoStartInfo {
        val path = appPath()
        if (path == null || os == Os.OTHER) {
            return currentState(error = "请通过 WaterTick.exe 启动后再设置（当前是开发模式运行）")
        }

        val error = when (os) {
            Os.WINDOWS -> setWindows(enabled, path)
            Os.MACOS -> setMac(enabled, path)
            Os.LINUX -> setLinux(enabled, path)
            Os.OTHER -> null
        }
        return currentState(error = error)
    }

    private fun currentState(error: String?): AutoStartInfo = AutoStartInfo(
        supported = isSupported(),
        enabled = isEnabled(),
        platformLabel = platformLabel(),
        error = error,
    )

    actual fun reconcile() {
        // 开发模式下没有稳定的可执行文件路径，无从比对
        val path = appPath() ?: return
        when (os) {
            Os.WINDOWS -> reconcileWindows(path)
            Os.MACOS -> reconcileMac(path)
            Os.LINUX -> reconcileLinux(path)
            Os.OTHER -> Unit
        }
    }

    /**
     * 已开启自启动但记录的不是当前 exe 时重写。
     * 只处理「已开启」的情况，没开启说明用户本来就不想要，不去擅自打开。
     */
    private fun reconcileWindows(path: String) {
        val (code, output) = reg("query", RUN_KEY, "/v", APP_NAME)
        if (code != 0) return
        val recorded = output.lineSequence()
            .firstOrNull { it.contains("REG_SZ", ignoreCase = true) }
            ?.substringAfter("REG_SZ", "")
            ?.trim()
            ?: return
        val recordedExe = exeFromCommand(recorded) ?: return
        if (recordedExe.equals(path, ignoreCase = true)) return
        setWindows(enabled = true, path = path)
    }

    /** 从 `"C:\path\app.exe" --autostart` 这样的启动命令里取出 exe 路径 */
    private fun exeFromCommand(value: String): String? {
        val text = value.trim()
        if (text.isEmpty()) return null
        val exe = if (text.startsWith("\"")) {
            text.removePrefix("\"").substringBefore("\"")
        } else {
            text.substringBefore(" --autostart", missingDelimiterValue = text).substringBefore(" ")
        }
        return exe.takeIf { it.isNotBlank() }
    }

    private fun reconcileMac(path: String) {
        val file = launchAgentFile()
        if (!file.isFile) return
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (text.contains("<string>${xmlEscape(path)}</string>")) return
        setMac(enabled = true, path = path)
    }

    private fun reconcileLinux(path: String) {
        val file = autostartDesktopFile()
        if (!file.isFile) return
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (text.contains("Exec=\"$path\"")) return
        setLinux(enabled = true, path = path)
    }

    private fun setWindows(enabled: Boolean, path: String): String? {
        val (code, output) = if (enabled) {
            // ProcessBuilder 不经过 shell，引号只用于注册表数据本身
            reg("add", RUN_KEY, "/v", APP_NAME, "/t", "REG_SZ", "/d", "\"$path\" --autostart", "/f")
        } else {
            reg("delete", RUN_KEY, "/v", APP_NAME, "/f")
        }
        // 关闭时条目本就不存在，reg 会返回非 0，也算成功
        val alreadyAbsent = !enabled && (
            output.contains("unable to find", ignoreCase = true) ||
                output.contains("找不到", ignoreCase = true)
            )
        if (code == 0 || alreadyAbsent) return null
        return "设置失败：${output.take(160)}"
    }

    private fun setMac(enabled: Boolean, path: String): String? {
        val file = launchAgentFile()
        return try {
            if (enabled) {
                file.parentFile.mkdirs()
                val escaped = xmlEscape(path)
                file.writeText(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                    <plist version="1.0">
                    <dict>
                      <key>Label</key><string>$MAC_LABEL</string>
                      <key>ProgramArguments</key>
                      <array><string>$escaped</string><string>--autostart</string></array>
                      <key>RunAtLoad</key><true/>
                    </dict>
                    </plist>
                    """.trimIndent(),
                )
            } else if (file.isFile) {
                file.delete()
            }
            null
        } catch (error: Throwable) {
            "设置失败：${error.message ?: "未知错误"}"
        }
    }

    private fun setLinux(enabled: Boolean, path: String): String? {
        val file = autostartDesktopFile()
        return try {
            if (enabled) {
                file.parentFile.mkdirs()
                file.writeText(
                    """
                    [Desktop Entry]
                    Type=Application
                    Name=WaterTick
                    Exec="$path" --autostart
                    Hidden=false
                    NoDisplay=false
                    X-GNOME-Autostart-enabled=true
                    """.trimIndent(),
                )
            } else if (file.isFile) {
                file.delete()
            }
            null
        } catch (error: Throwable) {
            "设置失败：${error.message ?: "未知错误"}"
        }
    }

    private fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    /** 调用 reg.exe。超过 [REG_TIMEOUT_SECONDS] 未返回就强制终止，避免卡住启动流程 */
    private fun reg(vararg args: String): Pair<Int, String> {
        return try {
            val exe = System.getenv("WINDIR")?.let { "$it\\System32\\reg.exe" } ?: "reg.exe"
            val process = ProcessBuilder(listOf(exe, *args))
                .redirectErrorStream(true)
                .start()
            // 先等退出再读输出：反过来读会一直阻塞到流关闭，超时保护就失效了
            if (process.waitFor(REG_TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS)) {
                val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
                process.exitValue() to output
            } else {
                process.destroyForcibly()
                -1 to "reg.exe 执行超时"
            }
        } catch (error: Throwable) {
            -1 to (error.message ?: "无法执行 reg.exe")
        }
    }
}
