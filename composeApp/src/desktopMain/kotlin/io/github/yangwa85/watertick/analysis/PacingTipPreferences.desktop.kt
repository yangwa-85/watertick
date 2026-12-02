package io.github.yangwa85.watertick.analysis

import java.util.prefs.Preferences

actual object PacingTipPreferences {
    private const val DATE_KEY = "pacing_tip_date"
    private const val COUNT_KEY = "pacing_tip_count"
    private const val LAST_AT_KEY = "pacing_tip_last_at"
    private const val LAST_KIND_KEY = "pacing_tip_last_kind"

    private val preferences = Preferences.userRoot().node("io/github/yangwa85/watertick")

    actual fun read(): PacingTipState? {
        val date = preferences.get(DATE_KEY, null) ?: return null
        return PacingTipState(
            date = date,
            count = preferences.getInt(COUNT_KEY, 0),
            lastShownAt = preferences.getLong(LAST_AT_KEY, 0L),
            lastKind = preferences.get(LAST_KIND_KEY, null),
        )
    }

    actual fun write(state: PacingTipState) {
        preferences.put(DATE_KEY, state.date)
        preferences.putInt(COUNT_KEY, state.count)
        preferences.putLong(LAST_AT_KEY, state.lastShownAt)
        preferences.put(LAST_KIND_KEY, state.lastKind ?: "")
    }
}
