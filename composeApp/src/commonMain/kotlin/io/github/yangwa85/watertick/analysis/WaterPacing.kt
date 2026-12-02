package io.github.yangwa85.watertick.analysis

/**
 * 饮水节奏建议（v2）。
 *
 * 判断顺序：
 * 1. 已达标 → 停止建议；
 * 2. 单次偏多（仅实时记录）；
 * 3. 长空档；
 * 4. 四段分布不合理；
 * 5. 明显低于最近两周的个人节奏。
 *
 * 原则：补录只计入总量，不参与节奏判断；记录不足时不下结论，
 * 避免把“忘记记录”误判成“喝得太少或太猛”。
 */
data class PacingEntry(
    val occurredAt: Long,
    val createdAt: Long,
    val amountMl: Int,
    /** 0 = 今天，1 = 昨天，最多参考 14 天 */
    val dayOffset: Int = 0,
    /** 饮水时间在当天的分钟数，用于分时段统计 */
    val minuteOfDay: Int = 0,
    /** 用户明确标记为“分几次补记”，不参与节奏判断 */
    val markedBackfill: Boolean = false,
)

enum class PacingTipKind {
    GOAL_MET,
    LARGE_SINGLE,
    LONG_GAP,
    MORNING_FRONT_LOAD,
    AFTERNOON_LOW,
    HABIT_BASELINE,
}

data class PacingSuggestion(
    val kind: PacingTipKind,
    val message: String,
)

object WaterPacing {

    /** 录入时间比饮水时间晚超过 20 分钟，视为补录 */
    private const val BACKFILL_GAP_MS = 20 * 60 * 1000L

    /** 单次超过该值提示拆分（产品经验值，不是医学标准） */
    private const val LARGE_SINGLE_ML = 500

    /** 清醒时段内超过该时长没有实时记录，视为长空档 */
    private const val LONG_GAP_MINUTES = 150

    /** 少于该数量的实时记录，不做节奏判断 */
    private const val MIN_REALTIME_ENTRIES = 3

    /** 个人基线至少需要的历史天数 */
    private const val BASELINE_DAYS = 5

    /** 四段分界：10:30、14:00、18:00 */
    private const val MORNING_END = 630
    private const val NOON_END = 840
    private const val AFTERNOON_END = 1080

    /** 时间点（当天分钟数）与累计目标占比 */
    private val CURVE = listOf(
        570 to 0.15,  // 9:30
        690 to 0.35,  // 11:30
        840 to 0.55,  // 14:00
        990 to 0.75,  // 16:30
        1140 to 0.90, // 19:00
        1290 to 1.00, // 21:30
    )

    /**
     * @param entries 当天所有记录（含补录）
     * @param history 最近 14 天记录，dayOffset 为 1..14
     * @param goalMl 用户设置的每日目标
     * @param nowMillis 当前时间
     * @param nowMinutes 当前本地时间（当天分钟数）
     * @param noonMillis 当天 12:00 的时间戳
     */
    fun suggest(
        entries: List<PacingEntry>,
        history: List<PacingEntry> = emptyList(),
        goalMl: Int,
        nowMillis: Long,
        nowMinutes: Int,
        noonMillis: Long,
        activeStartMinutes: Int,
        activeEndMinutes: Int,
    ): PacingSuggestion? {
        if (goalMl <= 0 || entries.isEmpty()) return null

        val total = entries.sumOf { it.amountMl }
        if (total >= goalMl) {
            return PacingSuggestion(PacingTipKind.GOAL_MET, "今日目标已完成，不用再勉强喝")
        }
        if (nowMinutes < activeStartMinutes || nowMinutes > activeEndMinutes) return null

        val realtime = entries.filter(::isRealtime)
        // 记录太少或几乎都是补录：不做节奏判断，交给原有的总量提示
        if (realtime.size < MIN_REALTIME_ENTRIES) return null
        val realtimeTotal = realtime.sumOf { it.amountMl }
        if (realtimeTotal <= 0) return null

        // 1. 单次偏多
        realtime.maxByOrNull { it.amountMl }?.takeIf { it.amountMl > LARGE_SINGLE_ML }?.let { entry ->
            return PacingSuggestion(
                PacingTipKind.LARGE_SINGLE,
                "这次记录 ${entry.amountMl} ml 偏多，下次拆成两次，每次 200 ml 左右",
            )
        }

        // 2. 长空档
        val lastOccurredAt = realtime.maxOf { it.occurredAt }
        val gapMinutes = ((nowMillis - lastOccurredAt) / 60_000L).toInt()
        val expectedMl = (goalMl * referenceRatio(nowMinutes)).toInt()
        if (gapMinutes >= LONG_GAP_MINUTES && total < expectedMl) {
            val gapLabel = if (gapMinutes >= 60) "${gapMinutes / 60} 小时" else "$gapMinutes 分钟"
            return PacingSuggestion(
                PacingTipKind.LONG_GAP,
                "距上次记录已 $gapLabel，若刚喝过可以补记；还没喝的话先来 200 ml",
            )
        }

        // 3. 四段分布：上午过于集中
        if (nowMinutes >= NOON_END) {
            val morningShare = realtime
                .filter { it.minuteOfDay < MORNING_END }
                .sumOf { it.amountMl }.toDouble() / realtimeTotal
            if (morningShare >= 0.45 && total < goalMl * 0.7) {
                return PacingSuggestion(
                    PacingTipKind.MORNING_FRONT_LOAD,
                    "上午喝水比较集中，下午容易不够，接下来分两次补 300 ml",
                )
            }
        }

        // 4. 四段分布：下午明显偏少
        if (nowMinutes >= AFTERNOON_END) {
            val afternoonMl = realtime
                .filter { it.minuteOfDay in NOON_END until AFTERNOON_END }
                .sumOf { it.amountMl }
            val afternoonShare = afternoonMl.toDouble() / realtimeTotal
            if (afternoonShare < 0.12 && total < goalMl * 0.85) {
                return PacingSuggestion(
                    PacingTipKind.AFTERNOON_LOW,
                    "下午记录偏少，接下来分两次补 300 ml，别都留到晚上",
                )
            }
        }

        // 5. 个人基线：最近两周同一时间通常已经喝了多少
        baselineByNow(history, nowMinutes)?.let { expectedByHabit ->
            val diff = expectedByHabit - total
            if (total < expectedByHabit * 0.7 && diff >= 200 && nowMinutes >= 600) {
                val addMl = minOf(200, diff).let { (it / 50) * 50 }.coerceAtLeast(100)
                return PacingSuggestion(
                    PacingTipKind.HABIT_BASELINE,
                    "按你最近两周的节奏，这个时间通常已有约 $expectedByHabit ml，现在补 $addMl ml 还来得及",
                )
            }
        }
        return null
    }

    /** 补录不参与节奏判断 */
    private fun isRealtime(entry: PacingEntry): Boolean =
        !entry.markedBackfill &&
            entry.amountMl > 0 &&
            entry.createdAt - entry.occurredAt <= BACKFILL_GAP_MS

    /**
     * 最近 14 天里，同一时间点之前通常已经记录了多少。
     * 只使用实时记录不少于 3 条的日子，避免补录日拉偏基线。
     */
    private fun baselineByNow(history: List<PacingEntry>, nowMinutes: Int): Int? {
        val days = history
            .filter { it.dayOffset in 1..14 }
            .groupBy { it.dayOffset }
            .filterValues { day -> day.count(::isRealtime) >= 3 }
        if (days.size < BASELINE_DAYS) return null
        val byNow = days.values
            .map { day -> day.filter { it.minuteOfDay <= nowMinutes }.sumOf { it.amountMl } }
            .sorted()
        return byNow[byNow.size / 2]
    }

    /** 当前时刻应完成的目标占比，按检查点线性插值；供建议和节奏图共用 */
    fun referenceRatio(nowMinutes: Int): Double {
        if (nowMinutes <= CURVE.first().first) return 0.1
        var previous = CURVE.first()
        for (point in CURVE) {
            if (nowMinutes <= point.first) {
                val span = point.first - previous.first
                val progress = if (span <= 0) 1.0 else (nowMinutes - previous.first).toDouble() / span
                return previous.second + (point.second - previous.second) * progress
            }
            previous = point
        }
        return 1.0
    }
}
