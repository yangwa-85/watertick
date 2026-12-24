package io.github.yangwa85.watertick

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.yangwa85.watertick.analysis.PacingEntry
import io.github.yangwa85.watertick.analysis.PacingTipLimiter
import io.github.yangwa85.watertick.analysis.WaterPacing
import io.github.yangwa85.watertick.reminder.DrinkingPlan
import io.github.yangwa85.watertick.reminder.ReminderMode
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.sync.SyncPhase
import io.github.yangwa85.watertick.sync.SyncUiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TodayScreen(
    records: List<DrinkRecord>,
    goal: Int,
    wide: Boolean,
    homeStyle: HomeStyle,
    accessories: Set<VesselAccessory>,
    showPacingChart: Boolean,
    reminderSettings: ReminderSettings,
    nextReminderAtEpochMillis: Long?,
    syncState: SyncUiState,
    onOpenReminder: () -> Unit,
    onSyncNow: () -> Unit,
    onAddRecord: () -> Unit,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    // 首页常驻时也要按分钟刷新：跨分钟后建议、下次提醒、节奏图当前时间与跨零点日期才不会停在旧值
    var nowMillis by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = Clock.System.now().toEpochMilliseconds()
            nowMillis = current
            val delayMs = (60_000L - current % 60_000L).coerceAtLeast(1_000L)
            delay(delayMs)
        }
    }
    val todayRecords = records.filter { it.dayOffset == 0 }
    val total = todayRecords.sumOf { it.amountMl }
    val progress = (total.toFloat() / goal).coerceIn(0f, 1f)
    val now = remember(nowMillis) {
        Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    }
    val nextReminderLabel = remember(nextReminderAtEpochMillis) {
        formatNextReminderForHome(nextReminderAtEpochMillis)
    }
    val todayPacingEntries = todayRecords.map { it.toPacingEntry() }
    val historyPacingEntries = records.filter { it.dayOffset in 1..14 }.map { it.toPacingEntry() }
    val pacingSuggestion = run {
        val nowMinutes = now.hour * 60 + now.minute
        WaterPacing.suggest(
            entries = todayPacingEntries,
            history = historyPacingEntries,
            goalMl = goal,
            nowMillis = nowMillis,
            nowMinutes = nowMinutes,
            noonMillis = nowMillis - (nowMinutes - 12 * 60) * 60_000L,
            activeStartMinutes = reminderSettings.activeStartMinutes,
            activeEndMinutes = reminderSettings.activeEndMinutes,
        )
    }
    // 节奏建议限频：每天最多 3 条，同类型 90 分钟内不重复
    var shownPacingTip by rememberSaveable { mutableStateOf<String?>(null) }
    var showTipDialog by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pacingSuggestion, now.date) {
        val suggestion = pacingSuggestion
        if (suggestion == null) {
            shownPacingTip = null
            return@LaunchedEffect
        }
        val todayKey = now.date.toString()
        if (PacingTipLimiter.shouldShow(suggestion.kind, nowMillis, todayKey)) {
            PacingTipLimiter.record(suggestion.kind, nowMillis, todayKey)
            shownPacingTip = suggestion.message
        } else {
            shownPacingTip = null
        }
    }
    val tip = shownPacingTip
        ?: smartTip(total = total, goal = goal, settings = reminderSettings, now = now)

    // 沉浸式：只有顶部的日期行给状态栏让位，背景和水杯一直画到屏幕最上面
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    // 小屏/横屏自动选紧凑水杯，保证水杯、节奏图和状态条尽量留在首屏
    val compactVessel = maxHeight < 720.dp || maxWidth < 360.dp
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = if (wide) 28.dp else 20.dp,
            end = if (wide) 28.dp else 20.dp,
            top = statusBarTop + if (wide) 12.dp else 6.dp,
            bottom = if (wide) 26.dp else 150.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(if (wide) 18.dp else 12.dp),
    ) {
        item {
            EnterFromBottom(index = 0) { HomeHeader(now, syncState, onSyncNow) }
        }

        if (wide) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        EnterFromBottom(index = 1) {
                            WaterDisplay(
                                style = homeStyle,
                                accessories = accessories,
                                total = total,
                                goal = goal,
                                progress = progress,
                                compact = true,
                                onClick = onAddRecord,
                            )
                        }
                        EnterFromBottom(index = 2) {
                            DailyStatusStrip(
                                nextReminderLabel = nextReminderLabel,
                                tip = tip,
                                onOpenReminder = onOpenReminder,
                                onOpenTip = { showTipDialog = true },
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(0.95f),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (showPacingChart && todayPacingEntries.isNotEmpty()) {
                            EnterFromBottom(index = 2) {
                                TodayPacingChart(
                                    entries = todayPacingEntries,
                                    goalMl = goal,
                                    startMinutes = reminderSettings.activeStartMinutes,
                                    endMinutes = reminderSettings.activeEndMinutes,
                                    nowMinutes = now.hour * 60 + now.minute,
                                )
                            }
                        }
                        EnterFromBottom(index = 2) {
                            TodayRecords(
                                records = todayRecords,
                                addHint = "点击水杯或按 Ctrl+Enter 开始记录",
                                onEditRecord = onEditRecord,
                                visibleRows = VISIBLE_TODAY_ROWS_WIDE,
                            )
                        }
                    }
                }
            }
        } else {
            item {
                EnterFromBottom(index = 1) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        WaterDisplay(
                            style = homeStyle,
                            accessories = accessories,
                            total = total,
                            goal = goal,
                            progress = progress,
                            compact = compactVessel,
                            onClick = onAddRecord,
                        )
                    }
                }
            }
            // 手机上节奏图紧跟水杯，放在首屏可见区域；状态条顺延到图表下方
            if (showPacingChart && todayPacingEntries.isNotEmpty()) {
                item {
                    EnterFromBottom(index = 2) {
                        TodayPacingChart(
                            entries = todayPacingEntries,
                            goalMl = goal,
                            startMinutes = reminderSettings.activeStartMinutes,
                            endMinutes = reminderSettings.activeEndMinutes,
                            nowMinutes = now.hour * 60 + now.minute,
                            compact = true,
                        )
                    }
                }
            }
            item {
                EnterFromBottom(index = 2) {
                    DailyStatusStrip(
                        nextReminderLabel = nextReminderLabel,
                        tip = tip,
                        onOpenReminder = onOpenReminder,
                        onOpenTip = { showTipDialog = true },
                    )
                }
            }
            // 今日记录由固定在底部的抽屉承载，上拉即可拉出完整记录页面
        }
    }
    if (!wide) {
        TodayRecordsDrawer(
            records = todayRecords,
            addHint = "点一下底部的加号开始记录",
            onEditRecord = onEditRecord,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (showTipDialog) {
        AlertDialog(
            onDismissRequest = { showTipDialog = false },
            title = { Text("节奏建议") },
            text = {
                Text(
                    "$tip\n\n建议会根据你近 14 天的饮水习惯和权威饮水节奏生成，每天最多提示 3 次；可随时调整提醒计划。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTipDialog = false
                        onOpenReminder()
                    },
                ) { Text("调整提醒") }
            },
            dismissButton = {
                TextButton(onClick = { showTipDialog = false }) { Text("知道了") }
            },
        )
    }
    }
}

@Composable
fun PageHeader(
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.headlineMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun HomeHeader(
    now: kotlinx.datetime.LocalDateTime,
    syncState: SyncUiState,
    onSyncNow: () -> Unit,
) {
    val dateLabel = remember(now.date) {
        val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[
            now.date.dayOfWeek.ordinal,
        ]
        "${now.monthNumber}月${now.dayOfMonth}日 · $weekday"
    }
    // 顶部只保留一行日期和同步状态，把首屏留给水杯；「今天」已由底部导航标识
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            dateLabel,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        SyncStatusPill(syncState, onSyncNow)
    }
}

/** 首页右上角的同步状态：一枚安静的胶囊，点击立即触发一次同步 */
@Composable
private fun SyncStatusPill(state: SyncUiState, onClick: () -> Unit) {
    val (icon, tint) = when (state.phase) {
        SyncPhase.DISABLED -> Icons.Rounded.CloudOff to MaterialTheme.colorScheme.onSurfaceVariant
        SyncPhase.SYNCING -> Icons.Rounded.CloudSync to MaterialTheme.colorScheme.primary
        SyncPhase.IDLE -> Icons.Rounded.CloudDone to MaterialTheme.colorScheme.primary
        SyncPhase.FAILED -> Icons.Rounded.CloudOff to MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClickLabel = "立即同步", onClick = onClick),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = state.label,
                tint = tint.copy(alpha = if (state.phase == SyncPhase.DISABLED) 0.7f else 1f),
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                state.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (state.phase == SyncPhase.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

private data class VesselColors(
    val primary: Color,
    val secondary: Color,
    val paleWater: Color,
    val glass: Color,
    val surface: Color,
)

@Composable
private fun vesselColors(): VesselColors = VesselColors(
    primary = MaterialTheme.colorScheme.primary,
    secondary = MaterialTheme.colorScheme.secondary,
    paleWater = MaterialTheme.colorScheme.primaryContainer,
    glass = MaterialTheme.colorScheme.outlineVariant,
    surface = MaterialTheme.colorScheme.surface,
)

/** 首页的水量展示：按样式画容器，中间叠加数字 */
@Composable
private fun WaterDisplay(
    style: HomeStyle,
    accessories: Set<VesselAccessory>,
    total: Int,
    goal: Int,
    progress: Float,
    compact: Boolean,
    onClick: (() -> Unit)? = null,
) {
    // 水位用慢一点的缓动，记录之后能看清水面抬升的过程
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "water-progress",
    )
    val animatedTotal by animateIntAsState(
        targetValue = total,
        animationSpec = tween(durationMillis = 760, easing = FastOutSlowInEasing),
        label = "water-total",
    )
    val colors = vesselColors()
    val vesselSize = when (style) {
        HomeStyle.CUP -> if (compact) DpSize(214.dp, 214.dp) else DpSize(264.dp, 264.dp)
        HomeStyle.BOTTLE -> if (compact) DpSize(180.dp, 244.dp) else DpSize(224.dp, 296.dp)
        HomeStyle.ORB -> if (compact) DpSize(236.dp, 236.dp) else DpSize(288.dp, 288.dp)
        HomeStyle.RING -> if (compact) DpSize(208.dp, 208.dp) else DpSize(258.dp, 258.dp)
    }
    // 吸管要伸出杯口，杯子上方留出空间；所有容器下方留一点画落影
    val headroom = if (style == HomeStyle.CUP) 30.dp else 4.dp
    val footroom = 16.dp
    // 水瓶的瓶身偏下，数字也要跟着下移
    val textTopPadding = headroom +
        if (style == HomeStyle.BOTTLE) vesselSize.height * 0.34f else 0.dp

    // 水面缓慢漂移、气泡缓慢上浮：用低频 tick 驱动，避免 60fps 每帧重绘
    // 整个 Canvas 每帧都会新建 Path / Brush 渐变，高频重绘是桌面端内存增长的主因
    var wavePhase by remember { mutableStateOf(0f) }
    var bubblePhase by remember { mutableStateOf(0f) }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(WindowVisibility.isVisible, windowInfo.isWindowFocused) {
        // 收进托盘或切到别的应用时停止重绘，回来再继续
        if (!WindowVisibility.isVisible || !windowInfo.isWindowFocused) return@LaunchedEffect
        while (true) {
            // 10fps 足够表现缓慢漂移；收进托盘后 LaunchedEffect 取消，彻底停止重绘
            delay(100)
            wavePhase = (wavePhase + 100f / 18_000f) % 1f
            bubblePhase = (bubblePhase + 100f / 11_000f) % 1f
        }
    }

    // 记录成功后，从杯底荡开一圈很淡的水纹
    val ripple = remember { Animatable(1f) }
    var previousTotal by remember { mutableIntStateOf(total) }
    LaunchedEffect(total) {
        if (total > previousTotal) {
            ripple.snapTo(0f)
            ripple.animateTo(1f, animationSpec = tween(1000, easing = LinearOutSlowInEasing))
        }
        previousTotal = total
    }

    val vesselInteraction = remember { MutableInteractionSource() }
    val vesselModifier = Modifier
        .size(vesselSize.width, vesselSize.height + headroom + footroom)
        .then(
            if (onClick != null) {
                Modifier
                    .clip(RoundedCornerShape(48.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = vesselInteraction,
                        indication = null,
                        onClickLabel = "记录喝水",
                        onClick = onClick,
                    )
            } else {
                Modifier
            },
        )
    Box(
        modifier = vesselModifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bodyHeight = vesselSize.height.toPx()
            // 容器背后一层极淡的水光，进度越高越亮
            drawVesselGlow(
                primary = colors.primary,
                centerY = headroom.toPx() + bodyHeight / 2f,
                radius = size.width * (0.46f + 0.12f * animatedProgress),
                intensity = 0.06f + 0.07f * animatedProgress,
            )
            translate(top = headroom.toPx()) {
                when (style) {
                    HomeStyle.CUP -> drawCup(
                        animatedProgress, colors, accessories, headroom.toPx(), bodyHeight,
                        wavePhase, bubblePhase,
                    )
                    HomeStyle.BOTTLE -> drawBottle(
                        animatedProgress, colors, accessories, bodyHeight,
                        wavePhase, bubblePhase,
                    )
                    HomeStyle.ORB -> drawOrb(
                        animatedProgress, colors, bodyHeight,
                        wavePhase, bubblePhase,
                    )
                    HomeStyle.RING -> drawRing(animatedProgress, colors, bodyHeight)
                }
                drawGroundShadow(colors, bodyHeight)
                drawWaterRipple(
                    rippleProgress = ripple.value,
                    bodyWidth = size.width,
                    bodyHeight = bodyHeight,
                    color = colors.secondary,
                )
            }
        }
        Column(
            modifier = Modifier.padding(
                top = textTopPadding,
                bottom = headroom + footroom + 18.dp,
                start = 20.dp,
                end = 20.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            VesselTexts(
                total = animatedTotal,
                goal = goal,
                surface = colors.surface,
            )
        }
    }
}

/** 容器背后的水光：从中心向外淡出，避免出现明显的圆形边界 */
private fun DrawScope.drawVesselGlow(
    primary: Color,
    centerY: Float,
    radius: Float,
    intensity: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(primary.copy(alpha = intensity), Color.Transparent),
            center = Offset(size.width / 2f, centerY),
            radius = radius,
        ),
        radius = radius,
        center = Offset(size.width / 2f, centerY),
    )
}

/** 一次性水纹：progress 从 0 到 1，椭圆环向外扩散并淡出 */
private fun DrawScope.drawWaterRipple(
    rippleProgress: Float,
    bodyWidth: Float,
    bodyHeight: Float,
    color: Color,
) {
    if (rippleProgress <= 0f || rippleProgress >= 1f) return
    val eased = 1f - (1f - rippleProgress) * (1f - rippleProgress)
    val radius = bodyWidth * (0.24f + eased * 0.34f)
    val fade = 1f - rippleProgress
    drawOval(
        color = color.copy(alpha = fade * 0.42f),
        topLeft = Offset(size.width / 2f - radius, bodyHeight + 4.dp.toPx()),
        size = Size(radius * 2f, radius * 0.30f),
        style = Stroke(width = 1.5.dp.toPx()),
    )
    drawOval(
        color = color.copy(alpha = fade * 0.22f),
        topLeft = Offset(size.width / 2f - radius * 0.78f, bodyHeight + 6.dp.toPx()),
        size = Size(radius * 1.56f, radius * 0.22f),
        style = Stroke(width = 1.dp.toPx()),
    )
}

/** 设置页里的小预览图，固定画在 62% 的水位；large 用于配饰设置里看得更清楚的大图 */
@Composable
fun HomeStylePreview(
    style: HomeStyle,
    accessories: Set<VesselAccessory> = VesselAccessory.Default,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val colors = vesselColors()
    val zoom = if (large) 2.4f else 1f
    val previewSize = when (style) {
        HomeStyle.CUP -> DpSize(46.dp, 60.dp)
        HomeStyle.BOTTLE -> DpSize(40.dp, 62.dp)
        HomeStyle.ORB -> DpSize(62.dp, 62.dp)
        HomeStyle.RING -> DpSize(62.dp, 62.dp)
    }
    val headroom = if (style == HomeStyle.CUP) 12.dp else 0.dp
    Canvas(
        modifier = modifier.size(
            previewSize.width * zoom,
            previewSize.height * zoom + headroom * zoom,
        ),
    ) {
        translate(top = headroom.toPx() * zoom) {
            val bodyHeight = previewSize.height.toPx() * zoom
            when (style) {
                HomeStyle.CUP -> drawCup(0.62f, colors, accessories, headroom.toPx() * zoom, bodyHeight)
                HomeStyle.BOTTLE -> drawBottle(0.62f, colors, accessories, bodyHeight)
                HomeStyle.ORB -> drawOrb(0.62f, colors, bodyHeight)
                HomeStyle.RING -> drawRing(0.62f, colors, bodyHeight)
            }
        }
    }
}

@Composable
private fun VesselTexts(total: Int, goal: Int, surface: Color) {
    // 数字上叠一层柔和的底色阴影，避免被水线生硬地穿过
    val halo = Shadow(color = surface.copy(alpha = 0.9f), blurRadius = 14f)
    val remaining = (goal - total).coerceAtLeast(0)
    // 只留两个信息：已喝多少、还差多少；百分比交给水位本身表达
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            total.formatThousands(),
            fontFamily = MaterialTheme.typography.headlineSmall.fontFamily ?: FontFamily.SansSerif,
            fontSize = 40.sp,
            lineHeight = 44.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.copy(shadow = halo),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "ml",
            style = MaterialTheme.typography.titleMedium.copy(shadow = halo),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 5.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        if (remaining > 0) "还差 ${remaining.formatThousands()} ml" else "今日目标已完成",
        style = MaterialTheme.typography.titleSmall.copy(shadow = halo),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** 在当前裁剪区域内画一层带波浪的水面，水面高 = (bottom - top) * progress；越深颜色越浓 */
private fun DrawScope.drawWater(
    progress: Float,
    colors: VesselColors,
    scale: Float = 1f,
    showBubbles: Boolean = true,
    top: Float = 0f,
    bottom: Float = size.height,
    phase: Float = 0f,
    bubblePhase: Float = 0f,
) {
    if (progress <= 0f) return
    val width = size.width
    val wave = 4.dp.toPx() * scale
    val waterTop = minOf(bottom - (bottom - top) * progress, bottom - 9.dp.toPx() * scale)
    val floor = bottom + wave
    val spanLeft = -wave * 2f
    val spanRight = width + wave * 2f
    val span = spanRight - spanLeft

    // 用采样点画一条真正在流动的水面：phase 递增时波形沿横向平移
    fun surfacePath(
        amplitude: Float,
        waveLength: Float,
        offset: Float,
        baseline: Float,
        close: Boolean,
    ): Path {
        val path = Path()
        val steps = 36
        for (index in 0..steps) {
            val x = spanLeft + span * index / steps
            val angle = ((x - spanLeft) / waveLength + phase + offset) * 2f * PI.toFloat()
            val y = baseline + sin(angle) * amplitude
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (close) {
            path.lineTo(spanRight, floor)
            path.lineTo(spanLeft, floor)
            path.close()
        }
        return path
    }

    val backBaseline = waterTop + wave * 0.45f
    val backWave = surfacePath(wave * 0.6f, width * 1.35f, 0.32f, backBaseline, true)
    drawPath(backWave, color = colors.primary.copy(alpha = 0.16f))

    val frontBaseline = waterTop + wave * 0.12f
    val frontWave = surfacePath(wave * 0.8f, width, 0f, frontBaseline, true)
    drawPath(
        frontWave,
        brush = Brush.verticalGradient(
            0f to lerp(colors.paleWater, colors.primary, 0.10f).copy(alpha = 0.94f),
            0.55f to lerp(colors.paleWater, colors.primary, 0.22f).copy(alpha = 0.92f),
            1f to lerp(colors.paleWater, colors.primary, 0.34f).copy(alpha = 0.90f),
            startY = waterTop,
            endY = bottom,
        ),
    )
    drawPath(
        path = surfacePath(wave * 0.8f, width, 0f, frontBaseline, false),
        color = colors.primary.copy(alpha = 0.34f),
        style = Stroke(width = 1.4.dp.toPx() * scale),
    )

    // 水里的小气泡：缓慢上浮，首尾淡出，循环点不会出现跳动
    if (showBubbles) {
        clipPath(frontWave) {
            waterBubbles.forEachIndexed { index, (xFraction, yFraction, radiusDp) ->
                val cycle = ((bubblePhase + index * 0.17f) % 1f + 1f) % 1f
                val fade = sin(cycle * PI.toFloat())
                if (fade > 0.03f) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.42f * fade),
                        radius = radiusDp.dp.toPx() * scale,
                        center = Offset(
                            width * xFraction,
                            top + (bottom - top) * (yFraction - cycle * 0.30f),
                        ),
                    )
                }
            }
        }
    }
}

/** 左侧的一条玻璃反光 */
private fun DrawScope.drawReflection(
    left: Float,
    top: Float,
    height: Float,
    width: Float = 9.dp.toPx(),
) {
    drawRoundRect(
        color = Color.White.copy(alpha = 0.16f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(width / 2f),
    )
}

/** 右壁上的一道刻度线 */
private fun DrawScope.drawTick(
    rightWall: Float,
    y: Float,
    length: Float,
    color: Color,
    scale: Float = 1f,
) {
    val wall = rightWall - 7.dp.toPx() * scale
    drawLine(
        color = color,
        start = Offset(wall - length, y),
        end = Offset(wall, y),
        strokeWidth = 1.5.dp.toPx() * scale,
        cap = StrokeCap.Round,
    )
}

/** 水里气泡的位置：(横向比例, 纵向比例, 半径 dp) */
private val waterBubbles = listOf(
    Triple(0.26f, 0.90f, 3.2f),
    Triple(0.32f, 0.83f, 2.2f),
    Triple(0.20f, 0.77f, 1.8f),
    Triple(0.29f, 0.70f, 2.6f),
    Triple(0.70f, 0.87f, 2.4f),
    Triple(0.62f, 0.93f, 1.8f),
    Triple(0.36f, 0.60f, 1.5f),
)

/** 容器下方的落影，和页面里其他卡片保持同样的层次感 */
private fun DrawScope.drawGroundShadow(colors: VesselColors, bodyHeight: Float) {
    val width = size.width
    val top = bodyHeight + 7.dp.toPx()
    val shadow = colors.primary.copy(alpha = 0.07f)
    drawOval(
        color = shadow,
        topLeft = Offset(width * 0.17f, top),
        size = Size(width * 0.66f, 13.dp.toPx()),
    )
    drawOval(
        color = shadow,
        topLeft = Offset(width * 0.30f, top + 2.dp.toPx()),
        size = Size(width * 0.40f, 8.dp.toPx()),
    )
}

/** 柠檬片：果皮 + 果肉 + 放射的瓣纹 */
private fun DrawScope.drawLemon(center: Offset, radius: Float) {
    drawCircle(Color(0xFFE0AE3A), radius, center)
    drawCircle(Color(0xFFF9E482), radius * 0.83f, center)
    val flesh = radius * 0.70f
    val segmentColor = Color.White.copy(alpha = 0.7f)
    repeat(8) { index ->
        val angle = index * 45f * PI.toFloat() / 180f
        drawLine(
            color = segmentColor,
            start = center,
            end = Offset(center.x + cos(angle) * flesh, center.y + sin(angle) * flesh),
            strokeWidth = radius * 0.08f,
        )
    }
    drawCircle(Color.White.copy(alpha = 0.7f), radius * 0.12f, center)
}

/** 橙片：比柠檬更深一点的暖色果皮，和蓝绿色水面形成互补 */
private fun DrawScope.drawOrangeSlice(center: Offset, radius: Float) {
    drawCircle(Color(0xFFE4853C), radius, center)
    drawCircle(Color(0xFFFBC57B), radius * 0.84f, center)
    val flesh = radius * 0.68f
    repeat(8) { index ->
        val angle = index * 45f * PI.toFloat() / 180f
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = center,
            end = Offset(center.x + cos(angle) * flesh, center.y + sin(angle) * flesh),
            strokeWidth = radius * 0.09f,
        )
    }
    drawCircle(
        color = Color.White.copy(alpha = 0.3f),
        radius = radius * 0.9f,
        center = center,
        style = Stroke(width = radius * 0.06f),
    )
    drawCircle(Color.White.copy(alpha = 0.72f), radius * 0.10f, center)
}

/** 一片薄荷叶 */
private fun DrawScope.drawMintLeaf(center: Offset, length: Float, leafWidth: Float, angle: Float) {
    rotate(degrees = angle, pivot = center) {
        val left = center.x - length / 2f
        val leaf = Path().apply {
            moveTo(left, center.y)
            quadraticBezierTo(center.x, center.y - leafWidth, left + length, center.y)
            quadraticBezierTo(center.x, center.y + leafWidth * 0.75f, left, center.y)
            close()
        }
        drawPath(leaf, Color(0xFF57AB6C))
        drawLine(
            color = Color.White.copy(alpha = 0.45f),
            start = Offset(left + length * 0.12f, center.y),
            end = Offset(left + length * 0.88f, center.y),
            strokeWidth = leafWidth * 0.12f,
        )
    }
}

/** 冰块：半透明的圆角方块，里面有一道折光 */
private fun DrawScope.drawIceCube(center: Offset, cubeSize: Float, angle: Float, scale: Float) {
    rotate(degrees = angle, pivot = center) {
        val topLeft = Offset(center.x - cubeSize / 2f, center.y - cubeSize / 2f)
        val corner = CornerRadius(cubeSize * 0.22f)
        drawRoundRect(Color.White.copy(alpha = 0.30f), topLeft, Size(cubeSize, cubeSize), corner)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.75f),
            topLeft = topLeft,
            size = Size(cubeSize, cubeSize),
            cornerRadius = corner,
            style = Stroke(width = 1.3.dp.toPx() * scale),
        )
        val inset = cubeSize * 0.26f
        drawLine(
            color = Color.White.copy(alpha = 0.6f),
            start = Offset(topLeft.x + inset, topLeft.y + cubeSize * 0.62f),
            end = Offset(topLeft.x + cubeSize * 0.62f, topLeft.y + inset),
            strokeWidth = 1.2.dp.toPx() * scale,
            cap = StrokeCap.Round,
        )
    }
}

/** 条纹吸管，base 是伸进杯子里的那一端，整体向右倾斜 */
private fun DrawScope.drawStraw(
    base: Offset,
    length: Float,
    angle: Float,
    strawWidth: Float,
    band: Float,
    stripe: Color,
    scale: Float,
) {
    rotate(degrees = angle, pivot = base) {
        val left = base.x - strawWidth / 2f
        var index = 0
        var y = base.y
        while (y > base.y - length) {
            val top = maxOf(y - band, base.y - length)
            val isStripe = index % 2 == 0
            drawRect(
                color = (if (isStripe) stripe else Color.White)
                    .copy(alpha = if (isStripe) 0.82f else 0.92f),
                topLeft = Offset(left, top),
                size = Size(strawWidth, y - top),
            )
            y = top
            index++
        }
        drawRoundRect(
            color = stripe.copy(alpha = 0.45f),
            topLeft = Offset(left, base.y - length),
            size = Size(strawWidth, length),
            cornerRadius = CornerRadius(strawWidth / 2f),
            style = Stroke(width = 1.dp.toPx() * scale),
        )
    }
}

/** 杯壁上凝结的小水珠：(横向比例, 纵向比例, 半径 dp) */
private fun DrawScope.drawDroplets(points: List<Triple<Float, Float, Float>>, scale: Float, color: Color) {
    points.forEach { (xFraction, yFraction, radiusDp) ->
        drawCircle(
            color = color,
            radius = radiusDp.dp.toPx() * scale,
            center = Offset(size.width * xFraction, size.height * yFraction),
        )
    }
}

/** 一朵五瓣小花 */
private fun DrawScope.drawFlower(center: Offset, radius: Float) {
    val petalRadius = radius * 0.46f
    val orbit = radius * 0.56f
    repeat(5) { index ->
        val angle = (index * 72f - 90f) * PI.toFloat() / 180f
        drawCircle(
            color = Color(0xFFF2A6B8),
            radius = petalRadius,
            center = Offset(center.x + cos(angle) * orbit, center.y + sin(angle) * orbit),
        )
    }
    drawCircle(Color(0xFFF7D35C), radius * 0.30f, center)
}

/** 三颗蓝莓，带果蒂和高光 */
private fun DrawScope.drawBlueberries(center: Offset, scale: Float) {
    val skin = Color(0xFF5C6DBE)
    val dark = Color(0xFF3D4A94)
    fun px(value: Float): Float = value.dp.toPx() * scale
    listOf(
        Triple(-6f, 2f, 5.5f),
        Triple(3f, -3f, 5f),
        Triple(5f, 5f, 4.2f),
    ).forEach { (dx, dy, r) ->
        val berry = Offset(center.x + px(dx), center.y + px(dy))
        drawCircle(dark, px(r), berry)
        drawCircle(skin, px(r - 0.8f), berry)
        drawCircle(dark, px(r * 0.28f), Offset(berry.x, berry.y - px(r * 0.35f)))
        drawCircle(
            color = Color.White.copy(alpha = 0.45f),
            radius = px(r * 0.20f),
            center = Offset(berry.x - px(r * 0.35f), berry.y + px(r * 0.3f)),
        )
    }
}

/** 鸡尾酒小纸伞：伞柄插在饮品里，伞面探出杯口，微微向右倾 */
private fun DrawScope.drawUmbrella(
    stickBottom: Offset,
    canopyRadius: Float,
    headroom: Float,
    scale: Float,
    colors: VesselColors,
) {
    val canopyCenterY = -headroom + canopyRadius + 2.dp.toPx() * scale
    rotate(degrees = 14f, pivot = stickBottom) {
        drawLine(
            color = Color(0xFFC9A27A),
            start = stickBottom,
            end = Offset(stickBottom.x, canopyCenterY),
            strokeWidth = 2.dp.toPx() * scale,
            cap = StrokeCap.Round,
        )
        val topLeft = Offset(stickBottom.x - canopyRadius, canopyCenterY - canopyRadius)
        val canopySize = Size(canopyRadius * 2f, canopyRadius * 2f)
        // 伞面：六个扇形交替
        repeat(6) { index ->
            drawArc(
                color = if (index % 2 == 0) colors.secondary else Color.White.copy(alpha = 0.92f),
                startAngle = 180f + index * 30f,
                sweepAngle = 30f,
                useCenter = true,
                topLeft = topLeft,
                size = canopySize,
            )
        }
        drawArc(
            color = colors.secondary.copy(alpha = 0.55f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = topLeft,
            size = canopySize,
            style = Stroke(width = 1.dp.toPx() * scale),
        )
        drawCircle(
            color = colors.secondary,
            radius = 2.2.dp.toPx() * scale,
            center = Offset(stickBottom.x, canopyCenterY - canopyRadius),
        )
    }
}

/** 玻璃杯：上宽下窄，底部圆角。headroom 是杯口上方留给吸管和纸伞伸出的空间 */
private fun DrawScope.drawCup(
    progress: Float,
    colors: VesselColors,
    accessories: Set<VesselAccessory>,
    headroom: Float,
    bodyHeight: Float,
    phase: Float = 0f,
    bubblePhase: Float = 0f,
) {
    val width = size.width
    val height = bodyHeight
    // 所有细节按杯子宽度等比缩放，设置页的预览图里比例也一致
    val scale = width / 236.dp.toPx()
    fun d(value: Float): Float = value.dp.toPx() * scale

    val bottomWidth = width * 0.78f
    val cornerRadius = d(22f)
    val sideInset = (width - bottomWidth) / 2f

    val cup = Path().apply {
        moveTo(0f, 0f)
        lineTo(sideInset, height - cornerRadius)
        quadraticBezierTo(sideInset, height, sideInset + cornerRadius, height)
        lineTo(width - sideInset - cornerRadius, height)
        quadraticBezierTo(width - sideInset, height, width - sideInset, height - cornerRadius)
        lineTo(width, 0f)
        close()
    }
    fun rightWallAt(y: Float): Float = width - sideInset * (y / height)
    fun leftWallAt(y: Float): Float = sideInset * (y / height)

    val hasWater = progress > 0f
    val waterTop = if (hasWater) minOf(height * (1f - progress), height - d(9f)) else height

    // 吸管：从杯内右下方斜着伸出杯口
    val strawBase = Offset(width * 0.70f, height * 0.84f)
    val strawAngle = if (scale < 0.95f) 12f else 15f
    val strawLength = (strawBase.y + headroom) / cos(strawAngle * PI.toFloat() / 180f)
    val strawWidth = d(9f)
    val hasStraw = VesselAccessory.STRAW in accessories
    val straw = {
        drawStraw(strawBase, strawLength, strawAngle, strawWidth, d(7f), colors.primary, scale)
    }

    // 小纸伞：伞柄插在杯子左侧，伞面探出杯口
    if (VesselAccessory.UMBRELLA in accessories) {
        drawUmbrella(
            stickBottom = Offset(width * 0.18f, height * 0.58f),
            canopyRadius = d(23f),
            headroom = headroom,
            scale = scale,
            colors = colors,
        )
    }

    // 吸管在杯口以上的那一段
    if (hasStraw && headroom > 0f) {
        clipRect(top = -headroom, bottom = 0f) { straw() }
    }

    clipPath(cup) {
        if (hasStraw) straw()
        drawWater(
            progress,
            colors,
            scale = scale,
            showBubbles = VesselAccessory.BUBBLES in accessories,
            top = 0f,
            bottom = height,
            phase = phase,
            bubblePhase = bubblePhase,
        )

        // 冰块：一块刚没入水面，一块沉在下面；水面上漂着小花时，冰块往下沉一点避开它
        val hasIce = VesselAccessory.ICE in accessories
        val iceDepth = if (VesselAccessory.FLOWER in accessories) 42f else 16f
        if (hasIce && hasWater && waterTop + d(iceDepth) < height - d(26f)) {
            drawIceCube(
                center = Offset(leftWallAt(waterTop + d(iceDepth)) + d(22f), waterTop + d(iceDepth)),
                cubeSize = d(22f),
                angle = -14f,
                scale = scale,
            )
        }
        if (hasIce && hasWater && progress > 0.45f) {
            drawIceCube(
                center = Offset(leftWallAt(height * 0.80f) + d(23f), height * 0.80f),
                cubeSize = d(15f),
                angle = 14f,
                scale = scale,
            )
        }

        // 蓝莓沉在左下角
        if (VesselAccessory.BERRY in accessories) {
            drawBlueberries(center = Offset(leftWallAt(height * 0.90f) + d(19f), height * 0.90f), scale = scale)
        }

        // 薄荷叶贴着右下角
        if (VesselAccessory.MINT in accessories) {
            drawMintLeaf(
                center = Offset(rightWallAt(height * 0.80f) - d(26f), height * 0.80f),
                length = d(21f),
                leafWidth = d(12f),
                angle = -28f,
            )
            drawMintLeaf(
                center = Offset(rightWallAt(height * 0.88f) - d(17f), height * 0.88f),
                length = d(15f),
                leafWidth = d(9f),
                angle = 24f,
            )
        }

        // 小花漂在左侧的水面上
        if (hasWater && VesselAccessory.FLOWER in accessories) {
            val radius = d(11f)
            val flowerY = (waterTop + radius * 0.25f)
                .coerceIn(d(14f) + radius, height - radius - d(8f))
            drawFlower(Offset(leftWallAt(flowerY) + radius + d(7f), flowerY), radius)
        }

        // 柠檬片漂在右侧的水面上
        if (hasWater && VesselAccessory.LEMON in accessories && progress >= 0.10f) {
            val radius = d(15f)
            val lemonY = (waterTop + radius * 0.25f)
                .coerceIn(d(14f) + radius, height - radius - d(8f))
            drawLemon(Offset(rightWallAt(lemonY) - radius - d(7f), lemonY), radius)
        }

        // 橙片挂在左侧杯壁偏下的位置，和柠檬上下错开
        if (VesselAccessory.ORANGE in accessories) {
            val radius = d(13f)
            drawOrangeSlice(
                center = Offset(leftWallAt(height * 0.74f) + radius + d(6f), height * 0.74f),
                radius = radius,
            )
        }

        if (VesselAccessory.DROPLETS in accessories) drawDroplets(
            points = listOf(
                Triple(0.86f, 0.60f, 2.2f),
                Triple(0.90f, 0.70f, 1.6f),
                Triple(0.80f, 0.52f, 1.4f),
                Triple(0.15f, 0.58f, 1.7f),
                Triple(0.19f, 0.68f, 1.2f),
            ),
            scale = scale,
            color = colors.primary.copy(alpha = 0.22f),
        )
        drawReflection(left = width * 0.13f, top = height * 0.16f, height = height * 0.34f, width = d(9f))
        drawReflection(left = width * 0.26f, top = height * 0.16f, height = height * 0.17f, width = d(4f))
    }

    // 刻度：25% / 50% / 75%
    listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
        val y = height * (1f - fraction)
        drawTick(
            rightWall = rightWallAt(y),
            y = y,
            length = d(if (fraction == 0.5f) 15f else 9f),
            color = colors.glass.copy(alpha = 0.9f),
            scale = scale,
        )
    }

    drawPath(cup, color = colors.glass, style = Stroke(width = 2.dp.toPx() * scale))
    // 杯口和杯壁的厚度
    drawLine(
        color = colors.primary.copy(alpha = 0.5f),
        start = Offset(0f, 0f),
        end = Offset(width, 0f),
        strokeWidth = 3.5.dp.toPx() * scale,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = colors.glass.copy(alpha = 0.4f),
        start = Offset(d(4f), d(5f)),
        end = Offset(width - d(4f), d(5f)),
        strokeWidth = 1.dp.toPx() * scale,
    )
}

/** 水瓶：瓶盖 + 瓶颈 + 弧形肩部 + 瓶身 */
private fun DrawScope.drawBottle(
    progress: Float,
    colors: VesselColors,
    accessories: Set<VesselAccessory>,
    bodyHeight: Float,
    phase: Float = 0f,
    bubblePhase: Float = 0f,
) {
    val width = size.width
    val height = bodyHeight
    val scale = width / 196.dp.toPx()
    fun d(value: Float): Float = value.dp.toPx() * scale

    val centerX = width / 2f
    val capHeight = height * 0.085f
    val neckHalf = width * 0.19f
    val capHalf = neckHalf + d(3f)
    val leftWall = width * 0.07f
    val rightWall = width - leftWall
    val neckBase = height * 0.21f
    val shoulderBase = height * 0.42f
    val curve = (shoulderBase - neckBase) * 0.6f
    val cornerRadius = d(16f)

    val body = Path().apply {
        moveTo(centerX - neckHalf, capHeight)
        lineTo(centerX - neckHalf, neckBase)
        cubicTo(centerX - neckHalf, neckBase + curve, leftWall, shoulderBase - curve, leftWall, shoulderBase)
        lineTo(leftWall, height - cornerRadius)
        quadraticBezierTo(leftWall, height, leftWall + cornerRadius, height)
        lineTo(rightWall - cornerRadius, height)
        quadraticBezierTo(rightWall, height, rightWall, height - cornerRadius)
        lineTo(rightWall, shoulderBase)
        cubicTo(rightWall, shoulderBase - curve, centerX + neckHalf, neckBase + curve, centerX + neckHalf, neckBase)
        lineTo(centerX + neckHalf, capHeight)
        close()
    }
    fun rightWallAt(y: Float): Float = when {
        y <= neckBase -> centerX + neckHalf
        y >= shoulderBase -> rightWall
        else -> {
            val t = (y - neckBase) / (shoulderBase - neckBase)
            (centerX + neckHalf) + (rightWall - centerX - neckHalf) * t
        }
    }

    val hasWater = progress > 0f
    val waterTop = if (hasWater) minOf(height * (1f - progress), height - d(9f)) else height

    clipPath(body) {
        drawWater(
            progress,
            colors,
            scale = scale,
            showBubbles = VesselAccessory.BUBBLES in accessories,
            top = 0f,
            bottom = height,
            phase = phase,
            bubblePhase = bubblePhase,
        )

        // 冰块贴着水面，没到瓶身之前不画；水面上漂着小花时再往下沉一点
        val iceDepth = if (VesselAccessory.FLOWER in accessories) 38f else 13f
        if (VesselAccessory.ICE in accessories && hasWater && waterTop + d(iceDepth) > shoulderBase + d(4f)) {
            drawIceCube(
                center = Offset(leftWall + d(19f), waterTop + d(iceDepth)),
                cubeSize = d(15f),
                angle = -12f,
                scale = scale,
            )
        }

        // 蓝莓沉在右下角
        if (VesselAccessory.BERRY in accessories) {
            drawBlueberries(center = Offset(rightWall - d(19f), height * 0.90f), scale = scale)
        }

        // 薄荷叶贴着左下角
        if (VesselAccessory.MINT in accessories) {
            drawMintLeaf(
                center = Offset(leftWall + d(20f), height * 0.86f),
                length = d(18f),
                leafWidth = d(10f),
                angle = -24f,
            )
            drawMintLeaf(
                center = Offset(leftWall + d(26f), height * 0.93f),
                length = d(13f),
                leafWidth = d(8f),
                angle = 32f,
            )
        }

        // 小花漂在左侧的水面上
        if (hasWater && VesselAccessory.FLOWER in accessories) {
            val radius = d(10f)
            val flowerY = (waterTop + radius * 0.25f)
                .coerceIn(shoulderBase + radius * 0.5f, height - radius - d(8f))
            drawFlower(Offset(leftWall + radius + d(7f), flowerY), radius)
        }

        // 柠檬片漂在右侧的水面上
        if (hasWater && VesselAccessory.LEMON in accessories && progress >= 0.10f) {
            val radius = d(12f)
            val lemonY = (waterTop + radius * 0.25f)
                .coerceIn(shoulderBase + radius * 0.5f, height - radius - d(8f))
            drawLemon(Offset(rightWall - radius - d(7f), lemonY), radius)
        }

        // 橙片沉在左侧瓶身偏下的位置
        if (VesselAccessory.ORANGE in accessories) {
            val radius = d(11f)
            drawOrangeSlice(
                center = Offset(leftWall + radius + d(7f), height * 0.74f),
                radius = radius,
            )
        }

        if (VesselAccessory.DROPLETS in accessories) drawDroplets(
            points = listOf(
                Triple(0.17f, 0.58f, 1.8f),
                Triple(0.84f, 0.66f, 2.0f),
                Triple(0.88f, 0.76f, 1.4f),
                Triple(0.80f, 0.84f, 1.7f),
                Triple(0.20f, 0.72f, 1.3f),
            ),
            scale = scale,
            color = colors.primary.copy(alpha = 0.22f),
        )
        drawReflection(
            left = leftWall + width * 0.06f,
            top = shoulderBase + height * 0.06f,
            height = height * 0.30f,
            width = d(9f),
        )
    }

    listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
        val y = height * (1f - fraction)
        drawTick(
            rightWall = rightWallAt(y),
            y = y,
            length = d(if (fraction == 0.5f) 14f else 9f),
            color = colors.glass.copy(alpha = 0.9f),
            scale = scale,
        )
    }

    drawPath(body, color = colors.glass, style = Stroke(width = 2.dp.toPx() * scale))
    // 瓶颈上的一圈边线
    drawLine(
        color = colors.glass.copy(alpha = 0.7f),
        start = Offset(centerX - neckHalf, capHeight + d(5f)),
        end = Offset(centerX + neckHalf, capHeight + d(5f)),
        strokeWidth = 1.dp.toPx() * scale,
    )
    // 瓶盖：主体 + 高光 + 两道防滑纹
    drawRoundRect(
        color = colors.primary,
        topLeft = Offset(centerX - capHalf, 0f),
        size = Size(capHalf * 2f, capHeight),
        cornerRadius = CornerRadius(d(5f)),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.22f),
        topLeft = Offset(centerX - capHalf * 0.62f, d(1.5f)),
        size = Size(capHalf * 0.34f, capHeight - d(3f)),
        cornerRadius = CornerRadius(d(2f)),
    )
    listOf(0.38f, 0.64f).forEach { fraction ->
        val y = capHeight * fraction
        drawLine(
            color = Color.White.copy(alpha = 0.30f),
            start = Offset(centerX + capHalf * 0.08f, y),
            end = Offset(centerX + capHalf * 0.82f, y),
            strokeWidth = 1.dp.toPx() * scale,
            cap = StrokeCap.Round,
        )
    }
}

/** 水球：圆球里装水，外圈是刻度和进度环 */
private fun DrawScope.drawOrb(
    progress: Float,
    colors: VesselColors,
    bodyHeight: Float,
    phase: Float = 0f,
    bubblePhase: Float = 0f,
) {
    val center = Offset(size.width / 2f, bodyHeight / 2f)
    val outerRadius = minOf(size.width, bodyHeight) / 2f
    val gaugeRadius = outerRadius - 7.dp.toPx()
    val waterRadius = outerRadius - 27.dp.toPx()

    for (index in 0 until 60) {
        val angle = (index * 6f - 90f) * PI.toFloat() / 180f
        val outer = gaugeRadius + 1.dp.toPx()
        val inner = outer - if (index % 5 == 0) 6.dp.toPx() else 3.dp.toPx()
        drawLine(
            color = colors.primary.copy(alpha = if (index % 5 == 0) 0.19f else 0.10f),
            start = Offset(center.x + cos(angle) * outer, center.y + sin(angle) * outer),
            end = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner),
            strokeWidth = if (index % 5 == 0) 1.4.dp.toPx() else 1.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }

    val ringRadius = outerRadius - 17.dp.toPx()
    drawCircle(
        color = colors.glass.copy(alpha = 0.8f),
        radius = ringRadius,
        style = Stroke(width = 3.5.dp.toPx()),
    )
    drawArc(
        brush = Brush.sweepGradient(
            colorStops = arrayOf(
                0f to colors.primary,
                0.55f to colors.primary,
                0.82f to colors.secondary,
                1f to colors.primary,
            ),
        ),
        startAngle = -90f,
        sweepAngle = 360f * progress,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2, ringRadius * 2),
        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
    )
    if (progress > 0.01f) {
        val endAngle = (-90f + 360f * progress) * PI.toFloat() / 180f
        drawCircle(
            color = colors.secondary,
            radius = 4.5.dp.toPx(),
            center = Offset(
                center.x + cos(endAngle) * ringRadius,
                center.y + sin(endAngle) * ringRadius,
            ),
        )
    }

    drawCircle(color = colors.surface, radius = waterRadius)
    clipPath(Path().apply { addOval(Rect(center, waterRadius)) }) {
        drawWater(
            progress = progress,
            colors = colors,
            top = center.y - waterRadius,
            bottom = center.y + waterRadius,
            phase = phase,
            bubblePhase = bubblePhase,
        )
    }
    drawCircle(
        color = colors.primary.copy(alpha = 0.13f),
        radius = waterRadius,
        style = Stroke(width = 1.dp.toPx()),
    )
}

/** 圆环：极简的粗进度环 */
private fun DrawScope.drawRing(progress: Float, colors: VesselColors, bodyHeight: Float) {
    val center = Offset(size.width / 2f, bodyHeight / 2f)
    val stroke = 14.dp.toPx()
    val radius = minOf(size.width, bodyHeight) / 2f - stroke / 2f - 2.dp.toPx()

    drawCircle(
        color = colors.paleWater.copy(alpha = 0.55f),
        radius = radius,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    if (progress > 0f) {
        drawArc(
            brush = Brush.sweepGradient(
                colorStops = arrayOf(
                    0f to colors.primary,
                    0.5f to colors.secondary,
                    1f to colors.primary,
                ),
            ),
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
    drawCircle(color = colors.primary.copy(alpha = 0.06f), radius = radius - stroke * 0.95f)
}

@Composable
private fun DailyStatusStrip(
    nextReminderLabel: String,
    tip: String,
    onOpenReminder: () -> Unit,
    onOpenTip: () -> Unit,
) {
    // 只留一行：建议 + 下次提醒；点建议看说明，点下次提醒进提醒设置
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 360.dp
        val containerModifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.cardRadius))
            .padding(horizontal = 4.dp, vertical = 6.dp)
        val tipModifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "查看建议说明", onClick = onOpenTip)
            .padding(vertical = 2.dp)
        val reminderModifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "提醒设置", onClick = onOpenReminder)
            .padding(horizontal = 4.dp, vertical = 2.dp)
        if (narrow) {
            Column(modifier = containerModifier) {
                Row(
                    modifier = tipModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = reminderModifier,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "下次 $nextReminderLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "提醒设置",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = containerModifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = tipModifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    modifier = reminderModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "下次 $nextReminderLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = "提醒设置",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * 根据进度、时段和提醒间隔给一句建议
 */
private fun DrinkRecord.toPacingEntry(): PacingEntry {
    val local = Instant.fromEpochMilliseconds(occurredAt)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    return PacingEntry(
        occurredAt = occurredAt,
        createdAt = createdAt,
        amountMl = amountMl,
        dayOffset = dayOffset,
        minuteOfDay = local.hour * 60 + local.minute,
        markedBackfill = source == "补记",
    )
}

private fun smartTip(
    total: Int,
    goal: Int,
    settings: ReminderSettings,
    now: kotlinx.datetime.LocalDateTime,
): String {
    val remaining = goal - total
    if (remaining <= 0) return "今日目标已完成，不用再勉强喝"
    if (!settings.enabled) {
        return if (total == 0) "今天还没喝水，开启提醒更容易坚持" else "还没开启提醒，到点提醒更容易喝够"
    }
    val minutesNow = now.hour * 60 + now.minute

    if (total == 0 && now.hour >= 10) {
        // 计划模式用当前这一杯的建议水量，其他模式给统一的 200 ml
        val cupMl = if (settings.mode == ReminderMode.PLAN) {
            DrinkingPlan.slotAt(settings, goal, minutesNow)?.amountMl
                ?: DrinkingPlan.slots(settings, goal).firstOrNull()?.amountMl
                ?: 200
        } else {
            200
        }
        return "今天还没喝水，先来一杯 $cupMl ml 吧"
    }

    val minutesLeft = settings.activeEndMinutes - minutesNow
    if (minutesLeft <= 0) return "今天的提醒时段结束了，还差 ${remaining} ml，明天再努力"

    // 计划模式：按全天排好的杯数给建议，比固定间隔更贴合目标
    val rounds = if (settings.mode == ReminderMode.PLAN) {
        val left = DrinkingPlan.slots(settings, goal).count { it.minuteOfDay > minutesNow }
        left.coerceIn(1, 16)
    } else {
        val interval = settings.intervalMinutes.coerceIn(15, 180)
        (minutesLeft / interval).coerceIn(1, 8)
    }
    val perDrink = ((remaining + rounds - 1) / rounds + 9) / 10 * 10
    if (perDrink > 500) return "还差 ${remaining} ml，每次多喝一点更容易达标"
    val endMinute = ((settings.activeEndMinutes % (24 * 60)) + 24 * 60) % (24 * 60)
    val endTime = "${(endMinute / 60).toString().padStart(2, '0')}:" +
        "${(endMinute % 60).toString().padStart(2, '0')}"
    // 文案尽量控制在一行内
    if (settings.mode == ReminderMode.PLAN) {
        return "还剩 $rounds 杯，每次约 $perDrink ml 可达标"
    }
    val interval = settings.intervalMinutes.coerceIn(15, 180)
    val cadence = if (interval == 60) "每小时" else "每 $interval 分钟"
    return "$endTime 前$cadence 喝 $perDrink ml 即可达标"
}

/**
 * 首页底部的今日喝水记录抽屉：默认只露出把手、标题和一条记录；
 * 在把手上向上拖就能把整页记录拉出来，向下拖、点遮罩或点「收起」收回。
 */
@Composable
private fun TodayRecordsDrawer(
    records: List<DrinkRecord>,
    addHint: String,
    onEditRecord: (DrinkRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestRecord = remember(records) { records.maxByOrNull { it.occurredAt } }
    val drawerTitle = if (latestRecord == null) {
        "今天还没有记录，点 + 开始"
    } else {
        "今日 ${records.size} 次 · 最近 ${formatClockTime(latestRecord.occurredAt)}"
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 收起时只露把手和标题：记录内容上拉后看，把首屏留给水杯和节奏
        val peekHeight = 64.dp
        val expandedHeight = maxHeight * 0.82f
        val peekPx = with(density) { peekHeight.toPx() }
        val expandedPx = with(density) { expandedHeight.toPx() }
        val height = remember { Animatable(peekPx) }

        // 首页先站好水杯和状态卡，记录抽屉再轻轻推上来
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(240)
            entered = true
        }
        val enterOffset by animateDpAsState(
            targetValue = if (entered) 0.dp else peekHeight,
            animationSpec = spring(dampingRatio = 0.92f, stiffness = Spring.StiffnessLow),
            label = "drawer-enter",
        )

        LaunchedEffect(records.size) {
            if (height.value.isNaN()) height.snapTo(if (expanded) expandedPx else peekPx)
        }

        fun settle(open: Boolean) {
            expanded = open
            scope.launch {
                height.animateTo(
                    if (open) expandedPx else peekPx,
                    tween(durationMillis = 480, easing = FastOutSlowInEasing),
                )
            }
        }

        val dragState = rememberDraggableState { delta ->
            scope.launch {
                height.snapTo((height.value - delta).coerceIn(peekPx, expandedPx))
            }
        }
        val onDragStopped: suspend CoroutineScope.(Float) -> Unit = { velocity ->
            val open = if (!expanded) {
                // 收起状态下，只要向上拖或向上甩就展开，不用拖过半屏
                velocity < 0f || height.value > peekPx + with(density) { 40.dp.toPx() }
            } else if (abs(velocity) > 480f) {
                velocity < 0f
            } else {
                height.value > (peekPx + expandedPx) / 2f
            }
            settle(open)
        }

        // 展开后在记录列表上往下拉（列表已在顶部）收起抽屉；
        // 收起时在列表上往上拉则展开——手势不用换地方
        val listNestedScroll = remember {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput) return Offset.Zero
                    if (expanded && available.y > 0) {
                        settle(false)
                        return Offset(0f, available.y)
                    }
                    if (!expanded && available.y < 0) {
                        settle(true)
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }
            }
        }

        // 展开时压暗上方内容，点一下即可收回
        val scrimAlpha = ((height.value - peekPx) / (expandedPx - peekPx)).coerceIn(0f, 1f) * 0.32f
        if (scrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
                    .clickable { settle(false) },
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset(y = enterOffset)
                .height(with(density) { height.value.toDp() })
                .clipToBounds(),
            shape = RoundedCornerShape(topStart = AppDimens.heroRadius, topEnd = AppDimens.heroRadius),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 14.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶部把手：上拉展开 / 下拉收起
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clickable { settle(!expanded) }
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = dragState,
                            onDragStopped = onDragStopped,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .padding(horizontal = 20.dp)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = dragState,
                            onDragStopped = onDragStopped,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        drawerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { settle(!expanded) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (expanded) "收起" else "展开",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                            contentDescription = if (expanded) "收起" else "展开全部记录",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (expanded) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    )
                    // 展开状态：正常滚动列表，滚到顶部后往下拉收起抽屉
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(listNestedScroll)
                            .padding(horizontal = 20.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        if (records.isEmpty()) {
                            item {
                                Text(
                                    addHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 14.dp),
                                )
                            }
                        }
                        items(records, key = { it.id }) { record ->
                            CompactRecordRow(record = record, onClick = { onEditRecord(record) })
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatClockTime(epochMillis: Long): String {
    val local = Instant.fromEpochMilliseconds(epochMillis)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}

/** 折叠时最多露出的记录条数：手机底部抽屉只露 1 条，宽屏右侧列有空间，多露几条 */
private const val VISIBLE_TODAY_ROWS = 1
private const val VISIBLE_TODAY_ROWS_WIDE = 4
private val RECORD_HEADER_HEIGHT = 40.dp
private val RECORD_ROW_HEIGHT = 40.dp

/**
 * 今日流水：默认只露出一条。手指往上划（标题栏或记录行上都行）把卡片"撑高"看全部，
 * 往下划或点"收起"再收回去
 */
@Composable
private fun TodayRecords(
    records: List<DrinkRecord>,
    addHint: String,
    onEditRecord: (DrinkRecord) -> Unit,
    visibleRows: Int = VISIBLE_TODAY_ROWS,
) {
    val expandable = records.size > visibleRows
    var expanded by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val collapsedPx = with(density) {
        // 标题 + 卡片上下内边距 + visibleRows 条记录
        (RECORD_HEADER_HEIGHT + RECORD_ROW_HEIGHT * visibleRows + 12.dp).toPx()
    }
    val fullPx = with(density) { (RECORD_HEADER_HEIGHT + RECORD_ROW_HEIGHT * records.size).toPx() }
    // 卡片高度用 Animatable 保存：拖动时跟手，松手后弹到"展开"或"收起"
    val height = remember { Animatable(Float.NaN) }

    // 首次进入或记录条数变化时，直接落到当前状态对应的高度
    LaunchedEffect(expandable, records.size) {
        if (!expandable) expanded = false
        if (height.value.isNaN() || !expandable || expanded) {
            height.snapTo(if (expanded) fullPx else collapsedPx)
        }
    }

    fun settle(open: Boolean) {
        expanded = open
        scope.launch {
            height.animateTo(
                if (open) fullPx else collapsedPx,
                tween(durationMillis = 480, easing = FastOutSlowInEasing),
            )
        }
    }

    // 手指往上滑，卡片跟着撑高；往下滑，收回
    val dragState = rememberDraggableState { delta ->
        scope.launch { height.snapTo((height.value - delta).coerceIn(collapsedPx, fullPx)) }
    }
    // 松手后：快速一甩按方向判断，慢慢拖按位置判断
    val onDragStopped: suspend CoroutineScope.(Float) -> Unit = { velocity ->
        val open = if (abs(velocity) > 500f) {
            velocity < 0f
        } else {
            height.value > (collapsedPx + fullPx) / 2f
        }
        settle(open)
    }
    val heightModifier = if (height.value.isNaN() || !expandable) {
        Modifier
    } else {
        Modifier
            .height(with(density) { height.value.toDp() })
            .clipToBounds()
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.cardRadius),
        color = MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = AppDimens.cardBorderAlpha),
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            Box(modifier = Modifier.fillMaxWidth().then(heightModifier)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RECORD_HEADER_HEIGHT)
                            .then(
                                if (expandable) {
                                    Modifier.draggable(
                                        orientation = Orientation.Vertical,
                                        state = dragState,
                                        onDragStopped = onDragStopped,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("今日流水", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        if (expandable) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { settle(!expanded) }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (expanded) "收起" else "全部 ${records.size} 条",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = if (expanded) "收起" else "展开全部记录",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .rotate(if (expanded) 0f else 180f),
                                )
                            }
                        }
                    }

                    // 收起状态下，在记录行上往上滑也能把卡片撑高；展开后记录行不再拦截，页面可以正常滚动
                    Box(
                        modifier = Modifier.fillMaxWidth().then(
                            if (expandable && !expanded) {
                                Modifier.draggable(
                                    orientation = Orientation.Vertical,
                                    state = dragState,
                                    onDragStopped = onDragStopped,
                                )
                            } else {
                                Modifier
                            },
                        ),
                    ) {
                        // Box 会把子元素都摆在左上角，记录行要用 Column 依次排下来
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (records.isEmpty()) {
                                Text(
                                    addHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 18.dp, top = 2.dp),
                                )
                            } else {
                                records.forEachIndexed { index, record ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                        )
                                    }
                                    CompactRecordRow(record = record, onClick = { onEditRecord(record) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactRecordRow(record: DrinkRecord, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(RECORD_ROW_HEIGHT)
            .clip(RoundedCornerShape(12.dp))
            .pressClick(pressedScale = 0.985f, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            record.time,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp),
            maxLines = 1,
        )
        Text(
            record.drink,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.82f),
        ) {
            Text(
                "${record.amountMl} ml",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                fontFamily = MaterialTheme.typography.headlineSmall.fontFamily ?: FontFamily.SansSerif,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
        }
    }
}

private fun Int.formatThousands(): String =
    toString().reversed().chunked(3).joinToString(",").reversed()

private fun formatNextReminderForHome(epochMillis: Long?): String {
    if (epochMillis == null) return "未开启"
    val zone = TimeZone.currentSystemDefault()
    val next = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone)
    val today = Clock.System.now().toLocalDateTime(zone).date
    val clock = "${next.hour.toString().padStart(2, '0')}:${
        next.minute.toString().padStart(2, '0')
    }"
    return when (next.date.toEpochDays() - today.toEpochDays()) {
        0 -> clock
        1 -> "明天 $clock"
        2 -> "后天 $clock"
        else -> "${next.monthNumber}月${next.dayOfMonth}日 $clock"
    }
}
