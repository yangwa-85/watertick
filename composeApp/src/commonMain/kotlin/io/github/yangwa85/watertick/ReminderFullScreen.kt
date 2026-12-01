package io.github.yangwa85.watertick

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.data.QuickAmounts
import kotlinx.coroutines.delay

/**
 * 桌面端全屏提醒遮罩：磨砂背景 + 中央录入卡片，代替系统通知。
 *
 * 设计要点（对齐参考软件）：
 * - 磨砂遮罩铺满整屏，几团柔和光晕营造平静感，而不是刺眼的纯色蒙层
 * - 顶部胶囊显示自动关闭倒计时，到点自动跳过，不会一直卡住用户
 * - 水量区与 App 内记录页保持一致：快捷量填数值 + 大数字两侧 ±50 步进 + 确认记录
 * - 底部「跳过」明确出口，不强迫喝水
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderFullScreen(
    message: String,
    todayTotalMl: Int,
    dailyGoalMl: Int,
    quickAmounts: List<Int>,
    autoCloseSeconds: Int = 30,
    onRecord: (amountMl: Int) -> Unit,
    onSkip: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var remaining by remember(message) { mutableIntStateOf(autoCloseSeconds) }

    // 每次弹窗重置倒计时；到点自动跳过（等同本次不记录）
    LaunchedEffect(message, autoCloseSeconds) {
        remaining = autoCloseSeconds
        while (remaining > 0) {
            delay(1000)
            remaining--
        }
        onSkip()
    }

    // 常用量全部展示：用户在设置里配了几个就显示几个（上限见 QuickAmounts.MAX）
    val amounts = remember(quickAmounts) {
        quickAmounts.filter { it in QuickAmounts.MIN_ML..QuickAmounts.MAX_ML }.distinct()
            .take(QuickAmounts.MAX)
            .ifEmpty { QuickAmounts.DEFAULTS }
    }
    // 当前待记录的水量：快捷量只负责填数值，真正提交要点下面的按钮
    var amount by remember(amounts) { mutableIntStateOf(amounts.first()) }
    val progress = if (dailyGoalMl > 0) {
        (todayTotalMl.toFloat() / dailyGoalMl).coerceIn(0f, 1f)
    } else {
        0f
    }
    val progressAnim by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 500),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 浅色磨砂底：透明度高，仍能隐约看到后面的内容
            .background(scheme.surface.copy(alpha = 0.82f))
            .clickable(onClick = onSkip),
        contentAlignment = Alignment.Center,
    ) {
        // 柔和光晕：纯装饰，clickable 不会挡住卡片（卡片在后绘制）
        GlowOrb(
            color = scheme.primary.copy(alpha = 0.18f),
            size = 300.dp,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 60.dp, top = 40.dp),
        )
        GlowOrb(
            color = scheme.tertiary.copy(alpha = 0.14f),
            size = 260.dp,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 80.dp, top = 80.dp),
        )
        GlowOrb(
            color = scheme.secondary.copy(alpha = 0.12f),
            size = 340.dp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 120.dp, bottom = 30.dp),
        )
        GlowOrb(
            color = scheme.primary.copy(alpha = 0.12f),
            size = 280.dp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 140.dp, bottom = 60.dp),
        )

        // 顶部自动关闭倒计时
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 44.dp)
                .clip(RoundedCornerShape(50))
                .background(scheme.surfaceVariant.copy(alpha = 0.9f))
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 7.dp),
        ) {
            Text(
                "$remaining 秒后自动关闭",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
            )
        }

        // 中央录入卡片
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(scheme.surface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(28.dp))
                .padding(horizontal = 32.dp, vertical = 30.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                "喝么么",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.primary,
                textAlign = TextAlign.Center,
            )
            Text(
                message.ifBlank { "水不是因为喝太多，反而可能是喝得太少" },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            // 今日进度
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "今日已记 $todayTotalMl ml",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        "目标 $dailyGoalMl ml",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(scheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressAnim)
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.primary),
                    )
                }
            }

            // 常用量：和记录页一样，点一下只是填数值，不直接提交
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                amounts.forEach { preset ->
                    ChoiceChip(
                        label = "$preset ml",
                        selected = amount == preset,
                        onClick = { amount = preset },
                    )
                }
            }

            // 容量是这块的主角：中间大数字，两侧圆形步进（与记录页同一套组件、同样 ±50）
            val shownAmount by animateIntAsState(
                targetValue = amount,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                label = "reminder-amount",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = amount > QuickAmounts.MIN_ML,
                    onClick = {
                        amount = (amount - QuickAmounts.STEP_ML).coerceAtLeast(QuickAmounts.MIN_ML)
                    },
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = shownAmount.toString(),
                            style = MaterialTheme.typography.displayMedium,
                            color = scheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "ml",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 9.dp),
                        )
                    }
                    Text(
                        text = "每次调整 ${QuickAmounts.STEP_ML} ml",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                    )
                }
                StepButton(
                    label = "+",
                    enabled = amount < QuickAmounts.MAX_ML,
                    onClick = {
                        amount = (amount + QuickAmounts.STEP_ML).coerceAtMost(QuickAmounts.MAX_ML)
                    },
                )
            }

            // 记录：一步确认，避免误触直接写库
            Button(
                onClick = { onRecord(amount) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    "记这一笔 · $amount ml",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }

            Text(
                "跳过 →",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

/** 装饰用柔光圆；用多层半透明圆叠加代替模糊，跨端渲染更稳。 */
@Composable
private fun GlowOrb(
    color: Color,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer(alpha = 0.9f)
            .drawBehind {
                drawCircle(color = color, radius = size.toPx() / 2f)
                drawCircle(color = color.copy(alpha = color.alpha * 0.6f), radius = size.toPx() / 3.2f)
            },
    )
}
