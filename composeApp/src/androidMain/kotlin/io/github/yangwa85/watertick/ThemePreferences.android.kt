package io.github.yangwa85.watertick

import android.app.Application
import android.content.Context
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.reminder.ReminderNotificationHelper
import io.github.yangwa85.watertick.widget.WaterWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

object AppContextHolder {
    lateinit var context: Context
}

class HeShuiApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.context = applicationContext
        ReminderNotificationHelper.ensureChannels(this)
        applicationScope.launch {
            AppContainer.repository.entries
                .combine(AppContainer.repository.dailyGoal) { _, _ -> Unit }
                .collect {
                    WaterWidgetUpdater.updateAll(this@HeShuiApplication)
                }
        }
    }
}

actual object ThemePreferences {
    private const val PREFS_NAME = "heshui_preferences"
    private const val THEME_KEY = "selected_theme"
    private const val ACCENT_KEY = "selected_accent"
    private const val DARK_MODE_KEY = "selected_dark_mode"
    private const val HOME_STYLE_KEY = "selected_home_style"
    private const val ACCESSORIES_KEY = "selected_accessories"
    private const val REMINDER_FULL_SCREEN_KEY = "reminder_full_screen"
    private const val SHOW_PACING_CHART_KEY = "show_pacing_chart"

    private val preferences
        get() = AppContextHolder.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    actual fun readThemeId(): String? = preferences.getString(THEME_KEY, null)

    actual fun writeThemeId(id: String) {
        preferences.edit().putString(THEME_KEY, id).apply()
        refreshWidgets()
    }

    actual fun readAccentHex(): String? = preferences.getString(ACCENT_KEY, null)

    actual fun writeAccentHex(hex: String?) {
        preferences.edit().apply {
            if (hex == null) remove(ACCENT_KEY) else putString(ACCENT_KEY, hex)
        }.apply()
        refreshWidgets()
    }

    actual fun readDarkMode(): String? = preferences.getString(DARK_MODE_KEY, null)

    actual fun writeDarkMode(id: String) {
        preferences.edit().putString(DARK_MODE_KEY, id).apply()
        refreshWidgets()
    }

    /** 主题、强调色或深浅模式变化后，让桌面小部件立即换成新配色 */
    private fun refreshWidgets() {
        runCatching { WaterWidgetUpdater.requestUpdate(AppContextHolder.context) }
    }

    actual fun readHomeStyleId(): String? = preferences.getString(HOME_STYLE_KEY, null)

    actual fun writeHomeStyleId(id: String) {
        preferences.edit().putString(HOME_STYLE_KEY, id).apply()
    }

    actual fun readAccessoryIds(): Set<String>? = preferences.getString(ACCESSORIES_KEY, null)
        ?.split(',')
        ?.filter { it.isNotBlank() }
        ?.toSet()

    actual fun writeAccessoryIds(ids: Set<String>) {
        preferences.edit().putString(ACCESSORIES_KEY, ids.joinToString(",")).apply()
    }

    actual fun readReminderFullScreen(): Boolean =
        preferences.getBoolean(REMINDER_FULL_SCREEN_KEY, true)

    actual fun writeReminderFullScreen(fullScreen: Boolean) {
        preferences.edit().putBoolean(REMINDER_FULL_SCREEN_KEY, fullScreen).apply()
    }

    actual fun readShowPacingChart(): Boolean =
        preferences.getBoolean(SHOW_PACING_CHART_KEY, true)

    actual fun writeShowPacingChart(show: Boolean) {
        preferences.edit().putBoolean(SHOW_PACING_CHART_KEY, show).apply()
    }
}
