package io.github.yangwa85.watertick.reminder

/**
 * 一天的喝水计划：按「提醒间隔」把清醒时段切成若干杯，
 * 再把「每日目标」均分到每一杯，自动避开午休。
 *
 * 例：目标 2000 ml、间隔 60 分钟、时段 07:00–22:00、午休 12:00–13:30
 *  → 约 14 杯、每杯约 140 ml；起床后第一杯略多、睡前最后一杯略少。
 *
 * 间隔越短提醒越密，适合结石、痛风等需要多饮水的情况；
 * 目标调高时每杯水量随之增加。用户也可以逐条调整时间点
 * （[ReminderSettings.planTimes]）。
 */
data class DrinkingPlanSlot(
    /** 距 0 点的分钟数 */
    val minuteOfDay: Int,
    /** 这一杯建议喝多少 */
    val amountMl: Int,
)

object DrinkingPlan {
    /** 每天最多排多少杯，避免目标很大时间隔又很小时无限膨胀 */
    private const val MAX_SLOTS = 24

    fun slots(settings: ReminderSettings, dailyGoalMl: Int): List<DrinkingPlanSlot> {
        val goal = dailyGoalMl.coerceIn(500, 6000)

        // 用户手动调过时间：按用户的时间点排，水量仍按目标分摊
        val custom = settings.planTimes
            .filter { it in 0 until 24 * 60 }
            .distinct()
            .sorted()
        if (custom.isNotEmpty()) {
            val amounts = amountsFor(goal, custom.size)
            return custom.mapIndexed { index, minute ->
                DrinkingPlanSlot(minuteOfDay = minute, amountMl = amounts[index])
            }
        }

        val interval = settings.planIntervalMinutes.coerceIn(15, 240)
        val segments = activeMinuteSegments(settings)
        val totalMinutes = segments.sumOf { it.second - it.first }
        if (totalMinutes <= 0) return emptyList()

        // 间隔决定杯数：间隔越短提醒越密，目标越大每杯越多
        val count = (totalMinutes.toFloat() / interval + 0.5f).toInt().coerceIn(1, MAX_SLOTS)
        val amounts = amountsFor(goal, count)

        return (0 until count).map { index ->
            // 取每段的中点分布，首杯不会贴着起床时间
            val fraction = (index + 0.5f) / count
            val elapsed = (totalMinutes * fraction).toInt().coerceIn(0, totalMinutes - 1)
            val minute = minuteForElapsed(segments, elapsed)
            DrinkingPlanSlot(
                // 对齐到 5 分钟刻度，时间表更整齐
                minuteOfDay = (minute / 5 * 5).coerceIn(0, 24 * 60 - 1),
                amountMl = amounts[index],
            )
        }.distinctBy { it.minuteOfDay }.sortedBy { it.minuteOfDay }
    }

    /**
     * 把目标水量分配到每一杯：
     * 起床后第一杯 300 ml（补充夜间流失），睡前最后一杯 100 ml（减少夜尿），
     * 中间各杯均分，符合「少量多次」的饮水建议。
     */
    private fun amountsFor(goal: Int, count: Int): List<Int> {
        if (count <= 0) return emptyList()
        if (count == 1) return listOf(goal)
        if (count == 2) {
            val first = ((goal * 0.6f).toInt() / 10) * 10
            return listOf(first, goal - first)
        }

        val first = (minOf(300, goal / 2) / 10) * 10
        val last = (minOf(100, goal / 4) / 10) * 10
        val middleCount = count - 2
        val middleTotal = goal - first - last
        val base = (middleTotal / middleCount / 10) * 10

        var left = middleTotal
        val middle = List(middleCount) { index ->
            val amount = if (index == middleCount - 1) left else base
            left -= amount
            amount
        }
        return listOf(first) + middle + listOf(last)
    }

    /** 计划里还没到的时间点数量，用来在首页/设置页显示「今天还剩几杯」 */
    fun remainingSlots(
        settings: ReminderSettings,
        dailyGoalMl: Int,
        nowMinuteOfDay: Int,
    ): Int = slots(settings, dailyGoalMl).count { it.minuteOfDay > nowMinuteOfDay }

    /** 当前时刻最近的一杯计划（用于提醒文案直接说「这杯喝多少」） */
    fun slotAt(
        settings: ReminderSettings,
        dailyGoalMl: Int,
        minuteOfDay: Int,
    ): DrinkingPlanSlot? = slots(settings, dailyGoalMl)
        .minByOrNull { kotlin.math.abs(it.minuteOfDay - minuteOfDay) }
        ?.takeIf { kotlin.math.abs(it.minuteOfDay - minuteOfDay) <= 30 }

    /** 一天的可用时段：生效范围内去掉午休，返回若干 [start, end) 分钟区间 */
    private fun activeMinuteSegments(settings: ReminderSettings): List<Pair<Int, Int>> {
        val start = settings.activeStartMinutes.coerceIn(0, 23 * 60 + 59)
        val end = settings.activeEndMinutes.coerceIn(start + 1, 24 * 60)
        val lunchStart = settings.lunchStartMinutes
        val lunchEnd = settings.lunchEndMinutes

        val hasLunchQuiet = settings.lunchQuiet && lunchEnd > lunchStart &&
            lunchEnd > start && lunchStart < end
        if (!hasLunchQuiet) return listOf(start to end)

        val cutStart = lunchStart.coerceIn(start, end)
        val cutEnd = lunchEnd.coerceIn(start, end)
        if (cutStart >= cutEnd) return listOf(start to end)

        return buildList {
            if (start < cutStart) add(start to cutStart)
            if (cutEnd < end) add(cutEnd to end)
        }
    }

    private fun minuteForElapsed(segments: List<Pair<Int, Int>>, elapsed: Int): Int {
        var remaining = elapsed
        segments.forEach { (segmentStart, segmentEnd) ->
            val length = segmentEnd - segmentStart
            if (remaining < length) return segmentStart + remaining
            remaining -= length
        }
        return segments.last().second - 1
    }
}
