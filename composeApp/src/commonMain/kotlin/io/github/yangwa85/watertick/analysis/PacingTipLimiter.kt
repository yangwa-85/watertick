package io.github.yangwa85.watertick.analysis

/** 节奏建议的本地展示记录，仅本机使用，不参与同步 */
data class PacingTipState(
    val date: String,
    val count: Int,
    val lastShownAt: Long,
    val lastKind: String?,
)

expect object PacingTipPreferences {
    fun read(): PacingTipState?
    fun write(state: PacingTipState)
}

object PacingTipLimiter {

    /** 每天最多展示的节奏建议条数 */
    private const val MAX_PER_DAY = 3

    /** 同类型建议的静默间隔 */
    private const val REPEAT_INTERVAL_MS = 90 * 60 * 1000L

    fun shouldShow(kind: PacingTipKind, nowMillis: Long, todayKey: String): Boolean {
        val state = PacingTipPreferences.read()
        if (state == null || state.date != todayKey) return true
        if (state.count >= MAX_PER_DAY) return false
        if (state.lastKind != kind.name) return true
        return nowMillis - state.lastShownAt >= REPEAT_INTERVAL_MS
    }

    fun record(kind: PacingTipKind, nowMillis: Long, todayKey: String) {
        val state = PacingTipPreferences.read()
        val count = if (state != null && state.date == todayKey) state.count + 1 else 1
        PacingTipPreferences.write(
            PacingTipState(
                date = todayKey,
                count = count,
                lastShownAt = nowMillis,
                lastKind = kind.name,
            ),
        )
    }
}
