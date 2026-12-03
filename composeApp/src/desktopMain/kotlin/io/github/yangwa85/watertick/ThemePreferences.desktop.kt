package io.github.yangwa85.watertick

import java.util.prefs.Preferences

actual object ThemePreferences {
    private const val THEME_KEY = "selected_theme"
    private const val ACCENT_KEY = "selected_accent"
    private const val DARK_MODE_KEY = "selected_dark_mode"
    private const val HOME_STYLE_KEY = "selected_home_style"
    private const val ACCESSORIES_KEY = "selected_accessories"
    private const val REMINDER_FULL_SCREEN_KEY = "reminder_full_screen"
    private const val SHOW_PACING_CHART_KEY = "show_pacing_chart"

    private val preferences = Preferences.userRoot().node("io/github/yangwa85/watertick")

    actual fun readThemeId(): String? =
        preferences.get(THEME_KEY, null)

    actual fun writeThemeId(id: String) {
        preferences.put(THEME_KEY, id)
    }

    actual fun readAccentHex(): String? = preferences.get(ACCENT_KEY, null)

    actual fun writeAccentHex(hex: String?) {
        if (hex == null) preferences.remove(ACCENT_KEY) else preferences.put(ACCENT_KEY, hex)
    }

    actual fun readDarkMode(): String? = preferences.get(DARK_MODE_KEY, null)

    actual fun writeDarkMode(id: String) {
        preferences.put(DARK_MODE_KEY, id)
    }

    actual fun readHomeStyleId(): String? = preferences.get(HOME_STYLE_KEY, null)

    actual fun writeHomeStyleId(id: String) {
        preferences.put(HOME_STYLE_KEY, id)
    }

    actual fun readAccessoryIds(): Set<String>? = preferences.get(ACCESSORIES_KEY, null)
        ?.split(',')
        ?.filter { it.isNotBlank() }
        ?.toSet()

    actual fun writeAccessoryIds(ids: Set<String>) {
        preferences.put(ACCESSORIES_KEY, ids.joinToString(","))
    }

    actual fun readReminderFullScreen(): Boolean =
        preferences.getBoolean(REMINDER_FULL_SCREEN_KEY, true)

    actual fun writeReminderFullScreen(fullScreen: Boolean) {
        preferences.putBoolean(REMINDER_FULL_SCREEN_KEY, fullScreen)
    }

    actual fun readShowPacingChart(): Boolean =
        preferences.getBoolean(SHOW_PACING_CHART_KEY, true)

    actual fun writeShowPacingChart(show: Boolean) {
        preferences.putBoolean(SHOW_PACING_CHART_KEY, show)
    }
}
