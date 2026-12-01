package io.github.yangwa85.watertick.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import io.github.yangwa85.watertick.AppDarkMode
import io.github.yangwa85.watertick.R
import io.github.yangwa85.watertick.ThemePreferences
import io.github.yangwa85.watertick.resolveAppColorScheme

/**
 * 小部件是 RemoteViews，用不了 Compose，这里把当前主题、强调色和深浅模式
 * 解析成几个 ARGB 整数和背景资源，保证小部件和 App 内配色一致。
 */
internal data class WidgetColors(
    val dark: Boolean,
    val backgroundRes: Int,
    val chipRes: Int,
    val onSurface: Int,
    val muted: Int,
    val accent: Int,
    val accentContainer: Int,
)

internal fun resolveWidgetColors(context: Context): WidgetColors {
    val preference = AppDarkMode.fromId(ThemePreferences.readDarkMode())
    val systemDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val dark = when (preference) {
        AppDarkMode.SYSTEM -> systemDark
        AppDarkMode.LIGHT -> false
        AppDarkMode.DARK -> true
    }
    val scheme = resolveAppColorScheme(
        themeId = ThemePreferences.readThemeId(),
        accentHex = ThemePreferences.readAccentHex(),
        dark = dark,
    )
    return WidgetColors(
        dark = dark,
        backgroundRes = if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
        chipRes = if (dark) R.drawable.widget_chip_dark else R.drawable.widget_chip_light,
        onSurface = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(),
        accent = scheme.primary.toArgb(),
        accentContainer = scheme.primaryContainer.toArgb(),
    )
}
