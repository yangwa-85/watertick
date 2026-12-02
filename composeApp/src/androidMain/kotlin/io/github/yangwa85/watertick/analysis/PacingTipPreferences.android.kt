package io.github.yangwa85.watertick.analysis

import android.content.Context
import io.github.yangwa85.watertick.AppContextHolder

actual object PacingTipPreferences {
    private const val PREFS_NAME = "heshui_preferences"
    private const val DATE_KEY = "pacing_tip_date"
    private const val COUNT_KEY = "pacing_tip_count"
    private const val LAST_AT_KEY = "pacing_tip_last_at"
    private const val LAST_KIND_KEY = "pacing_tip_last_kind"

    private val preferences
        get() = AppContextHolder.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    actual fun read(): PacingTipState? {
        val date = preferences.getString(DATE_KEY, null) ?: return null
        return PacingTipState(
            date = date,
            count = preferences.getInt(COUNT_KEY, 0),
            lastShownAt = preferences.getLong(LAST_AT_KEY, 0L),
            lastKind = preferences.getString(LAST_KIND_KEY, null),
        )
    }

    actual fun write(state: PacingTipState) {
        preferences.edit()
            .putString(DATE_KEY, state.date)
            .putInt(COUNT_KEY, state.count)
            .putLong(LAST_AT_KEY, state.lastShownAt)
            .putString(LAST_KIND_KEY, state.lastKind)
            .apply()
    }
}
