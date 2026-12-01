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

/** 与 composeApp/build.gradle.kts 里的 versionName 保持一致 */
actual fun appVersion(): String = "0.3.1-preview"
