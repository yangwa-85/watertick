package io.github.yangwa85.watertick

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private val weekdayShort = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun RealHistoryScreen(
    records: List<DrinkRecord>,
    goal: Int,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    val zone = TimeZone.currentSystemDefault()
    val today = rememberToday()
    var range by rememberSaveable { mutableStateOf("周") }
    var showWeeklyReport by rememberSaveable { mutableStateOf(false) }
    var anchorEpochDay by rememberSaveable { mutableIntStateOf(today.toEpochDays()) }
    // 记录锚点是「哪一天选的」：跨零点时，如果用户当时正停在今天，就自动跟到新的一天；
    // 已经翻到历史日期则保持不动，避免把用户正在看的页面顶掉。
    var anchorChosenOnEpochDay by rememberSaveable { mutableIntStateOf(today.toEpochDays()) }
    LaunchedEffect(today) {
        if (anchorEpochDay == anchorChosenOnEpochDay) {
            anchorEpochDay = today.toEpochDays()
        }
        anchorChosenOnEpochDay = today.toEpochDays()
    }
    val anchor = LocalDate.fromEpochDays(anchorEpochDay)
    val byDate = remember(records) {
        records.groupBy { record ->
            Instant.fromEpochMilliseconds(record.occurredAt)
                .toLocalDateTime(zone)
                .date
        }
    }

    val periodStart = when (range) {
        "日" -> anchor
        "月" -> LocalDate(anchor.year, anchor.monthNumber, 1)
        else -> anchor.minus(DatePeriod(days = anchor.dayOfWeek.ordinal))
    }
    val periodEnd = when (range) {
        "日" -> anchor
        "月" -> periodStart.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
        else -> periodStart.plus(DatePeriod(days = 6))
    }
    val canGoNext = periodEnd < today

    fun shiftPeriod(forward: Boolean) {
        anchorEpochDay = when (range) {
            "日" -> if (forward) anchor.plus(DatePeriod(days = 1)).toEpochDays()
            else anchor.minus(DatePeriod(days = 1)).toEpochDays()
            "月" -> {
                val month = LocalDate(anchor.year, anchor.monthNumber, 1)
                if (forward) month.plus(DatePeriod(months = 1)).toEpochDays()
                else month.minus(DatePeriod(months = 1)).toEpochDays()
            }
            else -> if (forward) anchor.plus(DatePeriod(days = 7)).toEpochDays()
            else anchor.minus(DatePeriod(days = 7)).toEpochDays()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { PageHeader(title = "历史", subtitle = "看清节奏，不制造打卡压力") }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { showWeeklyReport = true }) {
                    Text("本周周报图")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("日", "周", "月").forEach { item ->
                    ChoiceChip(
                        selected = range == item,
                        onClick = {
                            range = item
                            anchorEpochDay = today.toEpochDays()
                            anchorChosenOnEpochDay = today.toEpochDays()
                        },
                        label = "${item}视图",
                    )
                }
            }
        }
        item {
            PeriodNavigator(
                title = periodTitle(range, periodStart, periodEnd),
                canGoNext = canGoNext,
                onPrevious = { shiftPeriod(false) },
                onNext = { shiftPeriod(true) },
            )
        }

        when (range) {
            "日" -> {
                item {
                    DayHistoryCard(
                        date = anchor,
                        records = byDate[anchor].orEmpty(),
                        goal = goal,
                        onEditRecord = onEditRecord,
                    )
                }
            }
            "月" -> {
                item {
                    MonthHistoryCard(
                        today = today,
                        monthStart = periodStart,
                        byDate = byDate,
                        goal = goal,
                        onEditRecord = onEditRecord,
                    )
                }
            }
            else -> {
                item {
                    WeekHistoryCard(
                        today = today,
                        weekStart = periodStart,
                        byDate = byDate,
                        goal = goal,
                        onEditRecord = onEditRecord,
                    )
                }
            }
        }
    }

    if (showWeeklyReport) {
        val report = remember(records, goal, today) {
            buildWeeklyReport(records, goal, today, zone)
        }
        WeeklyReportDialog(
            report = report,
            onDismiss = { showWeeklyReport = false },
        )
    }
}

@Composable
private fun PeriodNavigator(
    title: String,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一时段")
        }
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(enabled = canGoNext, onClick = onNext) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "下一时段")
        }
    }
}

@Composable
private fun DayHistoryCard(
    date: LocalDate,
    records: List<DrinkRecord>,
    goal: Int,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    val total = records.sumOf { it.amountMl }
    val shownTotal by animateIntAsState(
        targetValue = total,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "day-total",
    )
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(formatDateLong(date), style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (records.isEmpty()) "没有记录" else "共 ${records.size} 次",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "$shownTotal / $goal ml",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (records.isEmpty()) {
                Text(
                    "这一天还没有饮水记录",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                records.sortedByDescending { it.occurredAt }.forEachIndexed { index, record ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        )
                    }
                    HistoryRecordRow(record, onClick = { onEditRecord(record) })
                }
            }
        }
    }
}

@Composable
private fun HistoryRecordRow(record: DrinkRecord, onClick: () -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    val timeLabel = remember(record.occurredAt) {
        val local = Instant.fromEpochMilliseconds(record.occurredAt).toLocalDateTime(zone)
        "${local.hour.toString().padStart(2, '0')}:${
            local.minute.toString().padStart(2, '0')
        }"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .pressClick(pressedScale = 0.985f, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            timeLabel,
            modifier = Modifier.width(74.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            record.drink,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "${record.amountMl} ml",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun WeekHistoryCard(
    today: LocalDate,
    weekStart: LocalDate,
    byDate: Map<LocalDate, List<DrinkRecord>>,
    goal: Int,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    val days = (0..6).map { weekStart.plus(DatePeriod(days = it)) }
    val totals = days.map { date -> byDate[date].orEmpty().sumOf { it.amountMl } }
    val weekRecords = days.flatMap { byDate[it].orEmpty() }
    val weekTotal = totals.sum()
    val achievedDays = totals.count { it >= goal && it > 0 }
    val elapsedDays = (today.toEpochDays() - weekStart.toEpochDays() + 1).coerceIn(0, 7)
    val average = if (elapsedDays == 0) 0 else weekTotal / elapsedDays
    var selectedEpochDay by rememberSaveable { mutableIntStateOf(today.toEpochDays()) }
    val selectedDate = LocalDate.fromEpochDays(selectedEpochDay)
        .takeIf { it in days }
        ?: days.lastOrNull { it <= today }
        ?: weekStart
    val selectedRecords = byDate[selectedDate].orEmpty()

    // 进入周视图时柱子从 0 长起来，按星期顺序错开一点
    var barsGrown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { barsGrown = true }

    AppCard(contentPadding = PaddingValues(20.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                SummaryValue(formatLiters(weekTotal), "本周总量")
                SummaryValue(formatLiters(average), "日均")
                SummaryValue("$achievedDays 天", "达成目标")
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth().height(176.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEachIndexed { index, date ->
                    val ratio = (totals[index].toFloat() / goal).coerceIn(0f, 1f)
                    val selected = date == selectedDate
                    val targetHeight = if (totals[index] > 0) ratio.coerceAtLeast(0.035f) else 0f
                    val barHeight by animateFloatAsState(
                        targetValue = if (barsGrown) targetHeight else 0f,
                        animationSpec = tween(
                            durationMillis = 620,
                            delayMillis = index * 45,
                            easing = FastOutSlowInEasing,
                        ),
                        label = "week-bar-$index",
                    )
                    val barColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        animationSpec = tween(200),
                        label = "week-bar-color-$index",
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedEpochDay = date.toEpochDays() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Text(
                            if (totals[index] == 0) "—" else "${totals[index]}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(barHeight)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                    .then(
                                        if (selected) {
                                            Modifier.background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary,
                                                        lerp(
                                                            MaterialTheme.colorScheme.primary,
                                                            MaterialTheme.colorScheme.secondary,
                                                            0.55f,
                                                        ),
                                                    ),
                                                ),
                                            )
                                        } else {
                                            Modifier.background(barColor)
                                        },
                                    ),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            weekdayShort[date.dayOfWeek.ordinal],
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(formatDateLong(selectedDate), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${selectedRecords.size} 次记录 · ${selectedRecords.sumOf { it.amountMl }} / $goal ml",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            selectedRecords.sortedByDescending { it.occurredAt }.forEach { record ->
                HistoryRecordRow(record, onClick = { onEditRecord(record) })
            }
            if (selectedRecords.isEmpty()) {
                Text(
                    "这一天还没有记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryValue(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MonthHistoryCard(
    today: LocalDate,
    monthStart: LocalDate,
    byDate: Map<LocalDate, List<DrinkRecord>>,
    goal: Int,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    val monthEnd = monthStart.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    val leading = monthStart.dayOfWeek.ordinal
    val days = buildList<LocalDate?> {
        repeat(leading) { add(null) }
        var date = monthStart
        while (date <= monthEnd) {
            add(date)
            date = date.plus(DatePeriod(days = 1))
        }
        while (size % 7 != 0) add(null)
    }
    var selectedEpochDay by rememberSaveable { mutableIntStateOf(today.toEpochDays()) }
    val selectedDate = LocalDate.fromEpochDays(selectedEpochDay)
        .takeIf { it in monthStart..monthEnd }
        ?: monthStart
    val selectedRecords = byDate[selectedDate].orEmpty()
    val monthTotals = days.filterNotNull().associate { date ->
        date to byDate[date].orEmpty().sumOf { it.amountMl }
    }
    val monthTotal = monthTotals.values.sum()
    val achievedDays = monthTotals.values.count { it >= goal && it > 0 }
    val elapsedDays = (today.toEpochDays() - monthStart.toEpochDays() + 1)
        .coerceIn(0, monthTotals.size)
    val dailyAverage = if (elapsedDays == 0) 0 else monthTotal / elapsedDays

    AppCard(contentPadding = PaddingValues(16.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                SummaryValue(formatLiters(monthTotal), "本月总量")
                SummaryValue(formatLiters(dailyAverage), "日均")
                SummaryValue("$achievedDays 天", "达成目标")
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayShort.forEach { day ->
                    Text(
                        day,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            days.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .padding(2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (date != null) {
                                val total = byDate[date].orEmpty().sumOf { it.amountMl }
                                val ratio = (total.toFloat() / goal).coerceIn(0f, 1f)
                                val selected = date == selectedDate
                                val background = when {
                                    selected -> MaterialTheme.colorScheme.primary
                                    total <= 0 -> Color.Transparent
                                    else -> MaterialTheme.colorScheme.primaryContainer.copy(
                                        alpha = 0.35f + ratio * 0.5f,
                                    )
                                }
                                val animatedBackground by animateColorAsState(
                                    targetValue = background,
                                    animationSpec = tween(200),
                                    label = "month-cell",
                                )
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(animatedBackground)
                                        .pressClick(pressedScale = 0.9f) {
                                            selectedEpochDay = date.toEpochDays()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        date.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = when {
                                            selected -> MaterialTheme.colorScheme.onPrimary
                                            total > 0 -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(formatDateLong(selectedDate), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${selectedRecords.size} 次记录 · ${selectedRecords.sumOf { it.amountMl }} / $goal ml",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            selectedRecords.sortedByDescending { it.occurredAt }.forEach { record ->
                HistoryRecordRow(record, onClick = { onEditRecord(record) })
            }
            if (selectedRecords.isEmpty()) {
                Text(
                    "这一天还没有记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun periodTitle(range: String, start: LocalDate, end: LocalDate): String =
    when (range) {
        "日" -> formatDateLong(start)
        "月" -> "${start.year}年${start.monthNumber}月"
        else -> {
            if (start.year == end.year) {
                "${start.monthNumber}月${start.dayOfMonth}日—${end.monthNumber}月${end.dayOfMonth}日"
            } else {
                "${start.year}年${start.monthNumber}月${start.dayOfMonth}日—" +
                    "${end.year}年${end.monthNumber}月${end.dayOfMonth}日"
            }
        }
    }

private fun formatDateLong(date: LocalDate): String {
    val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[
        date.dayOfWeek.ordinal,
    ]
    return "${date.monthNumber}月${date.dayOfMonth}日 $weekday"
}

private fun formatLiters(amountMl: Int): String {
    if (amountMl < 1000) return "$amountMl ml"
    val liters = amountMl / 1000
    val tenths = (amountMl % 1000) / 100
    return if (tenths == 0) "$liters L" else "$liters.$tenths L"
}
