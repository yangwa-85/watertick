package io.github.yangwa85.watertick

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector

enum class Destination(val label: String, val icon: ImageVector) {
    TODAY("今天", Icons.Rounded.WaterDrop),
    HISTORY("历史", Icons.Rounded.BarChart),
    REMINDER("提醒", Icons.Rounded.NotificationsNone),
    SETTINGS("我的", Icons.Rounded.Settings),
}

data class DrinkRecord(
    val id: String,
    val time: String,
    val drink: String,
    val amountMl: Int,
    val occurredAt: Long,
    val createdAt: Long = occurredAt,
    val source: String = "本机",
    val dayOffset: Int = 0,
)

data class RecordDraft(
    val amountMl: Int,
    val drink: String,
    val occurredAt: Long,
    val timeLabel: String,
)
