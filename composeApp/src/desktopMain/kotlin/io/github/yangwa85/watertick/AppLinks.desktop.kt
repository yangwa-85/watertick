package io.github.yangwa85.watertick

import java.awt.Desktop
import java.net.URI

actual fun openInBrowser(url: String): Boolean = runCatching {
    if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().browse(URI(url))
        true
    } else {
        false
    }
}.getOrDefault(false)

/**
 * jpackage 打包时会注入 -Djpackage.app-version（取自 build.gradle.kts 的 packageVersion），
 * 直接读它就不会再出现「关于页版本号写死、忘了跟着改」的问题。
 * 源码或 Gradle run 没有这个属性时显示 dev。
 */
actual fun appVersion(): String =
    System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } ?: "dev"
