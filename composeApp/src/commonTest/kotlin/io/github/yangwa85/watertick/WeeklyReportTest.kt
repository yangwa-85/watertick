package io.github.yangwa85.watertick

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WeeklyReportTest {
    private fun record(date: LocalDate, ml: Int, hour: Int = 9): DrinkRecord {
        val occurredAt = LocalDateTime(date, kotlinx.datetime.LocalTime(hour, 0))
            .toInstant(TimeZone.UTC)
            .toEpochMilliseconds()
        return DrinkRecord(
            id = "${date}-$hour",
            time = "09:00",
            drink = "白水",
            amountMl = ml,
            occurredAt = occurredAt,
        )
    }

    @Test
    fun buildsWeeklyTotalsAndStreak() {
        val today = LocalDate(2026, 12, 25) // 周五
        val records = listOf(
            record(LocalDate(2026, 12, 23), 1500),
            record(LocalDate(2026, 12, 24), 2100),
            record(LocalDate(2026, 12, 25), 1800),
        )
        val report = buildWeeklyReport(records, goalMl = 2000, today = today, zone = TimeZone.UTC)

        assertEquals(LocalDate(2026, 12, 21), report.weekStart)
        assertEquals(LocalDate(2026, 12, 27), report.weekEnd)
        assertEquals(5400, report.totalMl)
        assertEquals(3, report.recordedDays)
        assertEquals(1, report.goalDays)
        assertEquals(3, report.streakDays)
        assertEquals(1080, report.averageMl) // 5400 / 5 个已过天数
        assertTrue(report.days.first { it.isToday }.totalMl == 1800)
    }

    @Test
    fun emptyWeekShowsGentleInsight() {
        val report = buildWeeklyReport(
            records = emptyList(),
            goalMl = 2000,
            today = LocalDate(2026, 12, 25),
            zone = TimeZone.UTC,
        )
        assertEquals(0, report.totalMl)
        assertEquals(0, report.streakDays)
        assertTrue(report.insight.contains("还没有记录"))
    }
}
