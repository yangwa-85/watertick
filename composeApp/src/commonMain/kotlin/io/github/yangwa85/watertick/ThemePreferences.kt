package io.github.yangwa85.watertick

expect object ThemePreferences {
    fun readThemeId(): String?
    fun writeThemeId(id: String)
    fun readAccentHex(): String?
    fun writeAccentHex(hex: String?)
    fun readDarkMode(): String?
    fun writeDarkMode(id: String)
    fun readHomeStyleId(): String?
    fun writeHomeStyleId(id: String)
    fun readAccessoryIds(): Set<String>?
    fun writeAccessoryIds(ids: Set<String>)

    /** 桌面端提醒样式：true=全屏遮罩，false=窗口内弹窗；未设置时默认全屏 */
    fun readReminderFullScreen(): Boolean
    fun writeReminderFullScreen(fullScreen: Boolean)

    /** 首页是否显示「今日节奏」图；未设置时默认显示 */
    fun readShowPacingChart(): Boolean
    fun writeShowPacingChart(show: Boolean)
}
