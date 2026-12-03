package io.github.yangwa85.watertick

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.analysis.PacingEntry
import io.github.yangwa85.watertick.analysis.WaterPacing

/**
 * 今日节奏图：累计饮水量 + 参考区间 + 实时/补录标记 + 空档阴影。
 * 纯本地绘制，不参与同步。
 */
@Composable
fun TodayPacingChart(
    entries: List<PacingEntry>,
    goalMl: Int,
    startMinutes: Int,
    endMinutes: Int,
    nowMinutes: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (entries.isEmpty() || goalMl <= 0 || endMinutes <= startMinutes) return

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    var sum = 0
    val points = entries
        .sortedBy { it.minuteOfDay }
        .map { entry ->
            sum += entry.amountMl
            ChartPoint(
                minute = entry.minuteOfDay.coerceIn(startMinutes, endMinutes),
                amountAfter = sum,
                backfill = entry.markedBackfill || entry.createdAt - entry.occurredAt > BACKFILL_MS,
            )
        }

    AppCard(modifier, contentPadding = PaddingValues(if (compact) 12.dp else 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("今日节奏", style = MaterialTheme.typography.titleSmall)
            Text(
                "目标 $goalMl ml",
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )
        }
        Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 84.dp else 120.dp),
        ) {
            val width = size.width
            val height = size.height
            val span = (endMinutes - startMinutes).toFloat().coerceAtLeast(1f)
            fun x(minute: Int): Float =
                ((minute.coerceIn(startMinutes, endMinutes) - startMinutes) / span) * width
            fun y(amount: Int): Float =
                height - (amount.toFloat() / goalMl).coerceIn(0f, 1f) * height

            // 极浅的水平刻度线，让曲线有可读的高度参照
            listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
                drawLine(
                    color = outline.copy(alpha = 0.35f),
                    start = Offset(0f, height * (1f - fraction)),
                    end = Offset(width, height * (1f - fraction)),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // 参考区间：目标曲线上下 15%
            val samples = buildList {
                var m = startMinutes
                while (m < endMinutes) {
                    add(m)
                    m += 10
                }
                add(endMinutes)
            }
            val upperPoints = samples.map { m ->
                val ratio = WaterPacing.referenceRatio(m)
                Offset(x(m), y((goalMl * (ratio * 1.15).coerceAtMost(1.0)).toInt()))
            }
            val lowerPoints = samples.map { m ->
                val ratio = WaterPacing.referenceRatio(m)
                Offset(x(m), y((goalMl * (ratio * 0.85)).toInt()))
            }
            val band = Path().apply {
                moveTo(upperPoints.first().x, upperPoints.first().y)
                upperPoints.drop(1).forEach { lineTo(it.x, it.y) }
                lowerPoints.asReversed().forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(band, color = primary.copy(alpha = 0.08f))

            // 参考节奏虚线
            val reference = Path()
            var refFirst = true
            var minute = startMinutes
            while (minute <= endMinutes) {
                val px = x(minute)
                val py = y((goalMl * WaterPacing.referenceRatio(minute)).toInt())
                if (refFirst) {
                    reference.moveTo(px, py)
                    refFirst = false
                } else {
                    reference.lineTo(px, py)
                }
                minute += 10
            }
            drawPath(
                reference,
                color = primary.copy(alpha = 0.35f),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f)),
                ),
            )

            // 空档阴影：相邻两条实时记录超过 2.5 小时
            var previousMinute = startMinutes
            var previousRealtime = false
            points.forEach { point ->
                if (previousRealtime && !point.backfill) {
                    val gap = point.minute - previousMinute
                    if (gap >= 150 && point.minute <= nowMinutes) {
                        drawRect(
                            color = outline.copy(alpha = 0.16f),
                            topLeft = Offset(x(previousMinute), 0f),
                            size = androidx.compose.ui.geometry.Size(
                                width = x(point.minute) - x(previousMinute),
                                height = height,
                            ),
                        )
                    }
                }
                previousMinute = point.minute
                previousRealtime = !point.backfill
            }

            // 曲线下方的水色渐变，强调已喝掉的部分
            val area = Path()
            val areaNowX = x(nowMinutes)
            area.moveTo(x(startMinutes), y(0))
            var areaPrevious = 0
            points.forEach { point ->
                val px = x(point.minute)
                area.lineTo(px, y(areaPrevious))
                area.lineTo(px, y(point.amountAfter))
                areaPrevious = point.amountAfter
            }
            area.lineTo(areaNowX, y(areaPrevious))
            area.lineTo(areaNowX, height)
            area.lineTo(x(startMinutes), height)
            area.close()
            drawPath(
                area,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        secondary.copy(alpha = 0.20f),
                        secondary.copy(alpha = 0.03f),
                    ),
                ),
            )

            // 累计饮水折线
            val line = Path()
            line.moveTo(x(startMinutes), y(0))
            var previous = 0
            points.forEach { point ->
                val px = x(point.minute)
                line.lineTo(px, y(previous))
                line.lineTo(px, y(point.amountAfter))
                previous = point.amountAfter
            }
            line.lineTo(x(nowMinutes), y(previous))
            drawPath(
                line,
                color = secondary,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // 当前累计值的收尾圆点，比中途的记录点更醒目
            val endCenter = Offset(areaNowX, y(previous))
            drawCircle(surface, radius = 5.dp.toPx(), center = endCenter)
            drawCircle(secondary, radius = 3.dp.toPx(), center = endCenter)

            // 数据点：实心 = 实时，空心 = 补录
            points.forEach { point ->
                val center = Offset(x(point.minute), y(point.amountAfter))
                if (point.backfill) {
                    drawCircle(surface, radius = 4.5.dp.toPx(), center = center)
                    drawCircle(
                        primary,
                        radius = 4.5.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                } else {
                    drawCircle(primary, radius = 4.dp.toPx(), center = center)
                }
            }

            // 当前时间竖线
            drawLine(
                color = primary.copy(alpha = 0.35f),
                start = Offset(x(nowMinutes), 0f),
                end = Offset(x(nowMinutes), height),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatPacingClock(startMinutes), style = MaterialTheme.typography.labelSmall, color = muted)
            Text(formatPacingClock(endMinutes), style = MaterialTheme.typography.labelSmall, color = muted)
        }
        if (!compact) {
            Spacer(Modifier.height(4.dp))
            Text(
                "实心为实时记录，空心为补记，阴影为长时间没有记录",
                style = MaterialTheme.typography.labelSmall,
                color = muted,
            )
        }
    }
}

private const val BACKFILL_MS = 20 * 60 * 1000L

private data class ChartPoint(
    val minute: Int,
    val amountAfter: Int,
    val backfill: Boolean,
)

private fun formatPacingClock(minutes: Int): String {
    val normalized = ((minutes % (24 * 60)) + 24 * 60) % (24 * 60)
    return "${(normalized / 60).toString().padStart(2, '0')}:${
        (normalized % 60).toString().padStart(2, '0')
    }"
}
