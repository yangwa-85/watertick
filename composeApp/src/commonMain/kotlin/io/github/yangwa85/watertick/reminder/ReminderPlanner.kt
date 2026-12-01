package io.github.yangwa85.watertick.reminder

import io.github.yangwa85.watertick.data.WaterEntryEntity
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.ceil
import kotlin.math.max

object ReminderPlanner {
    private const val LOOKAHEAD_DAYS = 8
    private const val QUIET_AFTER_DRINK_MINUTES = 20

    fun nextTrigger(
        settings: ReminderSettings,
        now: Instant,
        entries: List<WaterEntryEntity>,
        dailyGoalMl: Int,
    ): Long? {
        if (!settings.enabled || !settings.localEnabled) return null
        if (settings.selectedDays.isEmpty()) return null
        if (settings.activeEndMinutes <= settings.activeStartMinutes) return null
        if (settings.mode == ReminderMode.FIXED && settings.fixedTimes.isEmpty()) return null

        val zone = TimeZone.currentSystemDefault()
        val nowDateTime = now.toLocalDateTime(zone)
        val today = nowDateTime.date
        val todayEpochDay = today.toEpochDays()
        val pausedToday = settings.pausedOnEpochDay == todayEpochDay.toLong()
        val todayTotal = totalForDate(entries, today, zone)
        val goalReachedToday = settings.stopAtGoal && todayTotal >= dailyGoalMl
        val latestDrinkAt = entries.maxOfOrNull { it.occurredAt }
        val nowMillis = now.toEpochMilliseconds()
        val lunchRange = lunchRange(settings)

        for (offset in 0..LOOKAHEAD_DAYS) {
            val date = LocalDate.fromEpochDays(todayEpochDay + offset)
            if ((date.dayOfWeek.ordinal + 1) !in settings.selectedDays) continue
            if (offset == 0 && (pausedToday || goalReachedToday)) continue

            val windowStart = date.atMinute(settings.activeStartMinutes, zone)
            val windowEnd = date.atMinute(settings.activeEndMinutes, zone)

            when (settings.mode) {
                ReminderMode.PLAN -> {
                    // 计划模式：按目标水量排好的全天时间点，自动避开午休
                    val quietUntil = if (settings.quietAfterDrink && latestDrinkAt != null) {
                        latestDrinkAt + QUIET_AFTER_DRINK_MINUTES * 60_000L
                    } else {
                        Long.MIN_VALUE
                    }
                    DrinkingPlan.slots(settings, dailyGoalMl)
                        .asSequence()
                        .map { date.atMinute(it.minuteOfDay, zone) }
                        .filter { it > nowMillis && it >= quietUntil }
                        .firstOrNull { it in windowStart..windowEnd }
                        ?.let { return it }
                }

                ReminderMode.FIXED -> {
                    settings.fixedTimes
                        .asSequence()
                        .filter { it in settings.activeStartMinutes until settings.activeEndMinutes }
                        .filterNot { lunchRange?.contains(it) == true }
                        .sorted()
                        .map { date.atMinute(it, zone) }
                        .firstOrNull { it > nowMillis }
                        ?.let { return it }
                }

                ReminderMode.PROGRESS -> {
                    progressCheckpoint(settings, date, zone)
                        .asSequence()
                        .map { checkpoint ->
                            var candidate = checkpoint
                            if (settings.quietAfterDrink && latestDrinkAt != null) {
                                candidate = max(
                                    candidate,
                                    latestDrinkAt + QUIET_AFTER_DRINK_MINUTES * 60_000L,
                                )
                            }
                            candidate
                        }
                        .filter { it in windowStart..windowEnd }
                        .firstOrNull { it > nowMillis }
                        ?.let { return it }
                }

                ReminderMode.INTERVAL -> {
                    // 间隔提醒必须可重复计算：切换规则页、云同步、重进页面都会触发重算。
                    // 若以「此刻」为基准，每算一次就往后推一个间隔——用户切走再切回时，
                    // 原定的下一次提醒就被顶掉了。
                    // 改成固定锚点 + 网格：锚点是最后一次喝水时间（喝水后重新计时）或
                    // 当天活动时段起点，取严格大于 now 的下一个网格点。
                    // 同一份配置反复算，结果恒定；只有真正改了配置才会换时间点。
                    val intervalMs = settings.intervalMinutes * 60_000L
                        .coerceAtLeast(1L)
                    val anchor = if (settings.resetAfterDrink && latestDrinkAt != null) {
                        latestDrinkAt
                    } else {
                        windowStart
                    }
                    val steps = if (nowMillis >= anchor) {
                        (nowMillis - anchor) / intervalMs + 1
                    } else {
                        1
                    }
                    var candidate = anchor + steps * intervalMs

                    // 喝水后的静默期：网格点若落在静默期内，顺延到下一个网格点，
                    // 而不是用 max 推到任意时刻——后者会让结果脱离网格，重算时漂移。
                    val quietUntil = if (settings.quietAfterDrink && latestDrinkAt != null) {
                        latestDrinkAt + QUIET_AFTER_DRINK_MINUTES * 60_000L
                    } else {
                        Long.MIN_VALUE
                    }
                    while (candidate <= quietUntil) candidate += intervalMs

                    // 早于活动窗口时，按网格推进到窗口内，而不是直接跳到 windowStart
                    if (candidate < windowStart) {
                        candidate += ((windowStart - candidate + intervalMs - 1) / intervalMs) * intervalMs
                    }
                    if (lunchRange != null) {
                        val local = Instant.fromEpochMilliseconds(candidate)
                            .toLocalDateTime(zone)
                        val minute = local.hour * 60 + local.minute
                        if (minute in lunchRange) {
                            candidate = instantAt(date, lunchRange.last + 1, zone)
                        }
                    }

                    if (candidate in windowStart..windowEnd && candidate > nowMillis) {
                        return candidate
                    }
                }
            }
        }
        return null
    }

    fun shouldShowProgressReminder(
        settings: ReminderSettings,
        at: Instant,
        entries: List<WaterEntryEntity>,
        dailyGoalMl: Int,
    ): Boolean {
        if (settings.mode != ReminderMode.PROGRESS) return true
        val zone = TimeZone.currentSystemDefault()
        val dateTime = at.toLocalDateTime(zone)
        val todayTotal = totalForDate(entries, dateTime.date, zone)
        val expected = expectedProgressAmount(settings, dateTime, dailyGoalMl)
        return todayTotal < expected
    }

    fun totalForDate(
        entries: List<WaterEntryEntity>,
        date: LocalDate,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): Int = entries
        .filter {
            Instant.fromEpochMilliseconds(it.occurredAt)
                .toLocalDateTime(zone)
                .date == date
        }
        .sumOf { it.amountMl }

    private fun progressCheckpoint(
        settings: ReminderSettings,
        date: LocalDate,
        zone: TimeZone,
    ): List<Long> {
        val segments = activeSegments(settings)
        val activeMinutes = segments.sumOf { it.end - it.start }
        if (activeMinutes <= 0) return emptyList()

        var progress = settings.progressPercent
        return buildList {
            while (progress <= 100) {
                val elapsed = (activeMinutes * progress + 99) / 100
                add(instantForElapsedMinute(date, segments, elapsed, zone))
                progress += settings.progressPercent
            }
        }.distinct().sorted()
    }

    private fun expectedProgressAmount(
        settings: ReminderSettings,
        dateTime: LocalDateTime,
        dailyGoalMl: Int,
    ): Int {
        val segments = activeSegments(settings)
        val activeMinutes = segments.sumOf { it.end - it.start }
        if (activeMinutes <= 0) return dailyGoalMl

        val minuteOfDay = dateTime.hour * 60 + dateTime.minute
        var elapsed = 0
        segments.forEach { segment ->
            when {
                minuteOfDay >= segment.end -> elapsed += segment.end - segment.start
                minuteOfDay > segment.start -> elapsed += minuteOfDay - segment.start
            }
        }
        val percent = ((elapsed * 100L) / activeMinutes).toInt().coerceIn(0, 100)
        return ceil(dailyGoalMl * percent / 100.0).toInt()
    }

    private data class MinuteSegment(val start: Int, val end: Int)

    private fun activeSegments(settings: ReminderSettings): List<MinuteSegment> {
        val active = MinuteSegment(settings.activeStartMinutes, settings.activeEndMinutes)
        val lunch = lunchRange(settings) ?: return listOf(active)
        val overlapStart = max(active.start, lunch.first)
        val overlapEnd = minOf(active.end, lunch.last + 1)
        if (overlapStart >= overlapEnd) return listOf(active)

        return buildList {
            if (active.start < overlapStart) {
                add(MinuteSegment(active.start, overlapStart))
            }
            if (overlapEnd < active.end) {
                add(MinuteSegment(overlapEnd, active.end))
            }
        }
    }

    private fun lunchRange(settings: ReminderSettings): IntRange? {
        if (!settings.lunchQuiet) return null
        val start = settings.lunchStartMinutes.coerceAtLeast(settings.activeStartMinutes)
        val end = settings.lunchEndMinutes.coerceAtMost(settings.activeEndMinutes)
        if (start >= end) return null
        return start until end
    }

    private fun instantForElapsedMinute(
        date: LocalDate,
        segments: List<MinuteSegment>,
        elapsedMinute: Int,
        zone: TimeZone,
    ): Long {
        var remaining = elapsedMinute.coerceAtLeast(0)
        segments.forEach { segment ->
            val length = segment.end - segment.start
            if (remaining < length) {
                return instantAt(date, segment.start + remaining, zone)
            }
            remaining -= length
        }
        val last = segments.last()
        return instantAt(date, last.end, zone)
    }

    private fun LocalDate.atMinute(minuteOfDay: Int, zone: TimeZone): Long =
        instantAt(this, minuteOfDay, zone)

    private fun instantAt(date: LocalDate, minuteOfDay: Int, zone: TimeZone): Long =
        LocalDateTime(
            date = date,
            time = LocalTime(hour = minuteOfDay / 60, minute = minuteOfDay % 60),
        ).toInstant(zone).toEpochMilliseconds()
}
