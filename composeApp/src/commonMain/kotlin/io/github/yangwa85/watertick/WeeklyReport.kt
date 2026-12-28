package io.github.yangwa85.watertick

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

data class WeeklyReportDay(
    val date: LocalDate,
    val label: String,
    val totalMl: Int,
    val isToday: Boolean,
)

data class WeeklyReport(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val days: List<WeeklyReportDay>,
    val goalMl: Int,
    val totalMl: Int,
    val averageMl: Int,
    val goalDays: Int,
    val recordedDays: Int,
    val streakDays: Int,
    val insight: String,
)

private val REPORT_WEEKDAYS = listOf("一", "二", "三", "四", "五", "六", "日")

fun buildWeeklyReport(
    records: List<DrinkRecord>,
    goalMl: Int,
    today: LocalDate,
    zone: TimeZone = TimeZone.currentSystemDefault(),
): WeeklyReport {
    val weekStart = today.minus(DatePeriod(days = today.dayOfWeek.ordinal))
    val weekEnd = weekStart.plus(DatePeriod(days = 6))
    val totalsByDate = records
        .groupBy { Instant.fromEpochMilliseconds(it.occurredAt).toLocalDateTime(zone).date }
        .mapValues { (_, items) -> items.sumOf { it.amountMl } }
    val days = (0..6).map { offset ->
        val date = weekStart.plus(DatePeriod(days = offset))
        WeeklyReportDay(
            date = date,
            label = REPORT_WEEKDAYS[date.dayOfWeek.ordinal],
            totalMl = totalsByDate[date] ?: 0,
            isToday = date == today,
        )
    }
    val totalMl = days.sumOf { it.totalMl }
    val elapsedDays = (today.toEpochDays() - weekStart.toEpochDays() + 1).coerceIn(1, 7)
    val averageMl = totalMl / elapsedDays
    val goalDays = days.count { it.date <= today && it.totalMl >= goalMl }
    val recordedDays = days.count { it.totalMl > 0 }
    val recordedDates = totalsByDate.filterValues { it > 0 }.keys
    var streakDays = 0
    var cursor = if (today in recordedDates) today else today.minus(DatePeriod(days = 1))
    while (cursor in recordedDates) {
        streakDays++
        cursor = cursor.minus(DatePeriod(days = 1))
    }
    val insight = when {
        totalMl <= 0 -> "这一周还没有记录，先从今天的一杯水开始。"
        goalDays >= 5 -> "本周 $goalDays 天达标，节奏很稳。"
        averageMl >= goalMl -> "日均 $averageMl ml，已经超过每日目标。"
        else -> "日均 $averageMl ml，距每日目标还差 ${(goalMl - averageMl).coerceAtLeast(0)} ml。"
    }
    return WeeklyReport(
        weekStart = weekStart,
        weekEnd = weekEnd,
        days = days,
        goalMl = goalMl,
        totalMl = totalMl,
        averageMl = averageMl,
        goalDays = goalDays,
        recordedDays = recordedDays,
        streakDays = streakDays,
        insight = insight,
    )
}

@Composable
fun WeeklyReportDialog(
    report: WeeklyReport,
    onDismiss: () -> Unit,
) {
    val graphicsLayer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WeeklyReportCard(
                    report = report,
                    modifier = Modifier.drawWithContent {
                        graphicsLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(graphicsLayer)
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = !exporting,
                        onClick = {
                            if (exporting) return@Button
                            exporting = true
                            message = null
                            scope.launch {
                                val result = runCatching {
                                    val bitmap = graphicsLayer.toImageBitmap()
                                    exportWeeklyReportPng(
                                        bitmap,
                                        "watertick-weekly-${report.weekStart}.png",
                                    )
                                }.getOrElse { error ->
                                    WeeklyReportExportResult(false, "生成失败：${error.message ?: "未知错误"}")
                                }
                                message = result.message
                                messageIsError = !result.success
                                exporting = false
                            }
                        },
                    ) {
                        Text(if (exporting) "生成中…" else "保存 / 分享周报图")
                    }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                message?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun WeeklyReportCard(
    report: WeeklyReport,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .width(360.dp)
            .clip(shape)
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column {
                Text(
                    "WATERTICK",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text("本周喝水周报", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "${report.weekStart.monthNumber}/${report.weekStart.dayOfMonth} - ${report.weekEnd.monthNumber}/${report.weekEnd.dayOfMonth}",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formatReportVolume(report.totalMl),
                style = MaterialTheme.typography.displaySmall,
                color = scheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "本周累计饮水 · 日均 ${report.averageMl} ml",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ReportStat("${report.goalDays} 天", "达成目标")
            ReportStat("${report.recordedDays} 天", "有记录")
            ReportStat("${report.streakDays} 天", "连续记录")
        }

        WeeklyReportBars(report)

        Text(
            report.insight,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
        Text(
            "目标 ${report.goalMl} ml / 天 · 免费开源 · 无广告 · 数据只在本机",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
    }
}

@Composable
private fun ReportStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WeeklyReportBars(report: WeeklyReport) {
    val scheme = MaterialTheme.colorScheme
    val maxValue = maxOf(report.goalMl, report.days.maxOfOrNull { it.totalMl } ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            val width = size.width
            val height = size.height
            val gap = width * 0.025f
            val barWidth = (width - gap * 6) / 7f
            val goalY = height - (report.goalMl.toFloat() / maxValue) * height
            // 目标虚线
            drawLine(
                color = scheme.primary.copy(alpha = 0.45f),
                start = Offset(0f, goalY),
                end = Offset(width, goalY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
            report.days.forEachIndexed { index, day ->
                val ratio = (day.totalMl.toFloat() / maxValue).coerceIn(0f, 1f)
                val barHeight = (height * ratio).coerceAtLeast(if (day.totalMl > 0) 4.dp.toPx() else 2.dp.toPx())
                val left = index * (barWidth + gap)
                val top = height - barHeight
                val color = when {
                    day.isToday -> scheme.primary
                    day.totalMl >= report.goalMl && day.totalMl > 0 -> scheme.primary.copy(alpha = 0.72f)
                    day.totalMl > 0 -> scheme.primary.copy(alpha = 0.32f)
                    else -> scheme.outlineVariant.copy(alpha = 0.35f)
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            report.days.forEach { day ->
                Text(
                    day.label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (day.isToday) scheme.primary else scheme.onSurfaceVariant,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

private fun formatReportVolume(ml: Int): String {
    if (ml < 1000) return "$ml ml"
    val liters = ml / 1000
    val tenths = (ml % 1000) / 100
    return if (tenths == 0) "$liters L" else "$liters.$tenths L"
}
