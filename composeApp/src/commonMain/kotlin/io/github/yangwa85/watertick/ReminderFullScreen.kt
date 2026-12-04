package io.github.yangwa85.watertick

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.data.QuickAmounts
import io.github.yangwa85.watertick.reminder.SnoozeOptions
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 桌面端全屏提醒遮罩：磨砂背景 + 中央录入卡片，代替系统通知。
 *
 * 设计要点（对齐参考软件）：
 * - 磨砂遮罩铺满整屏，几团柔和光晕营造平静感，而不是刺眼的纯色蒙层
 * - 顶部胶囊显示自动关闭倒计时，到点自动跳过，不会一直卡住用户
 * - 水量区与 App 内记录页保持一致：快捷量填数值 + 大数字两侧 ±50 步进 + 确认记录
 * - 底部提供快捷延后（5/10/15/30 分钟）与「跳过本次」，不想现在喝也能顺手处理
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
    snoozeOptions: List<Int> = SnoozeOptions,
    onSnooze: (minutes: Int) -> Unit = {},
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
        label = "reminder-progress",
    )
    val shownAmount by animateIntAsState(
        targetValue = amount,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "reminder-amount",
    )
    val remainingMl = (dailyGoalMl - todayTotalMl).coerceAtLeast(0)
    val countdownFraction = (remaining.toFloat() / autoCloseSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // 浅色竖向渐变：保留背后的模糊感，同时让中央卡片更聚焦
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.surface.copy(alpha = 0.92f),
                        scheme.surfaceVariant.copy(alpha = 0.88f),
                    ),
                ),
            )
            .clickable(onClick = onSkip),
        contentAlignment = Alignment.Center,
    ) {
        // 小屏或高缩放下卡片可能放不下：限高并允许滚动，避免内容被裁掉
        val cardMaxHeight = (maxHeight - 48.dp).coerceAtLeast(320.dp)
        // 柔和光晕：纯装饰，点击会穿透到外层遮罩
        GlowOrb(
            color = scheme.primary.copy(alpha = 0.16f),
            size = 420.dp,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 10.dp),
        )
        GlowOrb(
            color = scheme.tertiary.copy(alpha = 0.12f),
            size = 340.dp,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 60.dp, top = 60.dp),
        )
        GlowOrb(
            color = scheme.secondary.copy(alpha = 0.10f),
            size = 460.dp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 100.dp, bottom = 10.dp),
        )

        Box(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .padding(horizontal = 24.dp)
                .heightIn(max = cardMaxHeight)
                .clip(RoundedCornerShape(30.dp))
                .background(scheme.surface)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(30.dp))
                // 吃掉卡片范围内的点击，避免误触遮罩直接跳过
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) {},
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 顶部：标题 + 倒计时
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(scheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "喝水时间",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = scheme.onSurface,
                        )
                        Text(
                            "$remaining 秒后自动跳过",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))
                Text(
                    "喝口水，歇一会儿",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    message.ifBlank { "不用等到口渴，抿几口也算数" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))
                // 今日进度：左侧圆环，右侧还差多少
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ReminderProgressRing(
                        progress = progressAnim,
                        color = scheme.primary,
                        track = scheme.surfaceVariant,
                    )
                    Spacer(Modifier.width(20.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            if (dailyGoalMl > 0) "还差 $remainingMl ml" else "今日已记 $todayTotalMl ml",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = scheme.primary,
                        )
                        Text(
                            if (dailyGoalMl > 0) {
                                "已喝 $todayTotalMl ml · 目标 $dailyGoalMl ml"
                            } else {
                                "还没有设置每日目标"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "这次喝多少",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        "±${QuickAmounts.STEP_ML} ml 微调",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                Spacer(Modifier.height(10.dp))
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

                Spacer(Modifier.height(10.dp))
                // 容量是这块的主角：中间大数字，两侧圆形步进（与记录页同一套组件）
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
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = shownAmount.toString(),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontWeight = FontWeight.Bold,
                            ),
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
                    StepButton(
                        label = "+",
                        enabled = amount < QuickAmounts.MAX_ML,
                        onClick = {
                            amount = (amount + QuickAmounts.STEP_ML).coerceAtMost(QuickAmounts.MAX_ML)
                        },
                    )
                }

                Spacer(Modifier.height(20.dp))
                // 记录：一步确认，避免误触直接写库
                Button(
                    onClick = { onRecord(amount) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        "记录 $amount ml",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
                Spacer(Modifier.height(16.dp))
                // 快捷延后：现在不想喝时，点一下就顺延，不用再进设置
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "稍后提醒",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        snoozeOptions.forEach { minutes ->
                            ChoiceChip(
                                label = "$minutes 分钟",
                                selected = false,
                                onClick = { onSnooze(minutes) },
                            )
                        }
                    }
                }
                TextButton(onClick = onSkip) {
                    Text(
                        "跳过本次",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            // 顶部倒计时细轨：随剩余时间收缩，比纯文字更有「在走」的感觉
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(scheme.surfaceVariant.copy(alpha = 0.7f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(countdownFraction)
                        .fillMaxHeight()
                        .background(scheme.primary.copy(alpha = 0.35f)),
                )
            }
        }
    }
}

/** 今日完成度圆环：中间显示百分比，外圈随进度推进 */
@Composable
private fun ReminderProgressRing(
    progress: Float,
    color: Color,
    track: Color,
) {
    Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 9.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (progress > 0.001f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${(progress * 100).roundToInt()}%",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = color,
            )
            Text(
                "今日",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
