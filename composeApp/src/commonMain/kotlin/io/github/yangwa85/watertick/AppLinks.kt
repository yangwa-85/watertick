package io.github.yangwa85.watertick

/** 项目主页与发布页 */
const val PROJECT_URL = "https://github.com/yangwa-85/watertick"
const val PROJECT_RELEASES_URL = "$PROJECT_URL/releases/latest"

/** 用系统浏览器打开链接，失败返回 false */
expect fun openInBrowser(url: String): Boolean

/** 当前应用版本号（Android 读 PackageManager，桌面与 versionName 保持一致） */
expect fun appVersion(): String
