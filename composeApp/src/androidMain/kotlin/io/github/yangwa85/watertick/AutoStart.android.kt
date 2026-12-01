package io.github.yangwa85.watertick

actual object AutoStart {
    actual fun isSupported(): Boolean = false

    actual fun isEnabled(): Boolean = false

    actual fun platformLabel(): String = ""

    actual fun setEnabled(enabled: Boolean): AutoStartInfo = AutoStartInfo(
        supported = false,
        enabled = false,
        platformLabel = "",
    )

    actual fun reconcile() = Unit
}
