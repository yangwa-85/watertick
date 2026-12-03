package io.github.yangwa85.watertick

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * 桌面端提醒弹窗：提醒即录入，不再走系统通知。
 *
 * 只做一件事——选水量 → 记一笔；另外给「稍后 N 分钟」和「跳过本次」两个出口，
 * 「稍后」只顺延这一轮，不会让下一轮常规提醒也跟着推迟。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderRecordDialog(
    message: String,
    quickAmounts: List<Int>,
    drinkOptions: List<String>,
    initialDrink: String,
    snoozeMinutes: Int,
    onRecord: (amountMl: Int, drink: String) -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit,
) {
    // 默认选中常用水量和上次喝的饮品，减少点击
    val presets = quickAmounts.ifEmpty { listOf(200, 250, 350) }
    var selectedAmount by remember(presets) {
        mutableIntStateOf(presets.firstOrNull() ?: 250)
    }
    var selectedDrink by remember(initialDrink, drinkOptions) {
        mutableStateOf(
            initialDrink.takeIf { it in drinkOptions }
                ?: drinkOptions.firstOrNull()
                ?: "白水",
        )
    }

    AlertDialog(
        onDismissRequest = onSkip,
        modifier = Modifier.fillMaxWidth(0.62f).heightIn(min = 400.dp),
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
        title = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(42.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "该喝水了",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (drinkOptions.size > 1) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        drinkOptions.forEach { drink ->
                            ChoiceChip(
                                label = drink,
                                selected = selectedDrink == drink,
                                onClick = { selectedDrink = drink },
                            )
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { amount ->
                        ChoiceChip(
                            label = "$amount ml",
                            selected = selectedAmount == amount,
                            onClick = { selectedAmount = amount },
                        )
                    }
                }
                Button(
                    onClick = { onRecord(selectedAmount, selectedDrink) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        "记录 $selectedAmount ml",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSnooze) { Text("稍后 $snoozeMinutes 分钟") }
        },
        dismissButton = {
            TextButton(onClick = onSkip) { Text("跳过本次") }
        },
    )
}
