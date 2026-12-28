package io.github.yangwa85.watertick

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * 时间选择器：主窗口够高时用表盘，极矮窗口改成输入框。
 * 阈值留出余量，默认 1024×680 窗口扣除标题栏后仍稳定使用表盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaptiveTimePicker(state: TimePickerState, windowHeight: Dp) {
    if (windowHeight >= 600.dp) {
        TimePicker(state = state)
    } else {
        TimeInput(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    windowHeight: Dp = 720.dp,
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AdaptiveTimePicker(state = pickerState, windowHeight = windowHeight)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour, pickerState.minute) }) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordTimeDialog(
    now: LocalDateTime,
    initialEpochDay: Int,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (epochDay: Int, hour: Int, minute: Int) -> Unit,
    windowHeight: Dp = 720.dp,
) {
    val todayEpochDay = now.date.toEpochDays()
    var epochDay by rememberSaveable {
        mutableIntStateOf(initialEpochDay.coerceAtMost(todayEpochDay))
    }
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )
    val selectedDate = LocalDate.fromEpochDays(epochDay)
    val dayOffset = todayEpochDay - epochDay
    val isFuture = epochDay > todayEpochDay ||
        (epochDay == todayEpochDay &&
            (pickerState.hour > now.hour ||
                (pickerState.hour == now.hour && pickerState.minute > now.minute)))
    val dayLabel = remember(now.date, epochDay) {
        when (dayOffset) {
            0 -> "今天"
            1 -> "昨天"
            2 -> "前天"
            else -> "${selectedDate.monthNumber}月${selectedDate.dayOfMonth}日"
        }
    }
    val weekdayLabel = remember(selectedDate) {
        listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[
            selectedDate.dayOfWeek.ordinal,
        ]
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择记录时间") },
        text = {
            DialogScrollableContent(windowHeight = windowHeight) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { epochDay -= 1 }) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "前一天")
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(dayLabel, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${selectedDate.year}年$weekdayLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        enabled = epochDay < todayEpochDay,
                        onClick = { epochDay += 1 },
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "后一天")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 1, 2).forEach { offset ->
                        ChoiceChip(
                            selected = dayOffset == offset,
                            onClick = { epochDay = todayEpochDay - offset },
                            label = when (offset) {
                                1 -> "昨天"
                                2 -> "前天"
                                else -> "今天"
                            },
                        )
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AdaptiveTimePicker(state = pickerState, windowHeight = windowHeight)
                }
                if (isFuture) {
                    Text(
                        "记录时间不能晚于现在",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else {
                    Text(
                        "$dayLabel ${pickerState.hour.toString().padStart(2, '0')}:${pickerState.minute.toString().padStart(2, '0')}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isFuture,
                onClick = { onConfirm(epochDay, pickerState.hour, pickerState.minute) },
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
