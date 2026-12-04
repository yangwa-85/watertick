package io.github.yangwa85.watertick

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * 全 App 共用的形状、留白与动效基准。
 * 页面里只引用这里的档位，不再各写一套圆角和透明度。
 */
object AppDimens {
    /** 内容卡：流水、设置分区、历史卡片 */
    val cardRadius = 22.dp

    /** 次级容器：折叠标题行、内嵌面板 */
    val panelRadius = 18.dp

    /** 主状态卡与浮层：提醒摘要、记录浮层、底部导航 */
    val heroRadius = 26.dp

    val cardAlpha = 0.86f
    val cardBorderAlpha = 0.62f
    val pagePadding = 20.dp
}

object AppMotion {
    /** 轻反馈：按压、选中态 */
    const val quick = 160

    /** 常规入场 */
    const val base = 340

    /** 水位、进度这类一次性变化 */
    const val slow = 900

    /** 首屏分段入场的间隔 */
    const val stagger = 55
}

/**
 * 当前自然日，跨过零点后自动更新。
 *
 * 桌面端常驻托盘、手机端常驻后台时组合不会重建；如果「今天」只在首次组合时取一次，
 * 第二天再打开窗口仍会按昨天的日期算 dayOffset，首页/历史会继续显示昨天的数据。
 */
@Composable
fun rememberToday(): LocalDate {
    fun currentDate() = Clock.System.now()
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date

    var today by remember { mutableStateOf(currentDate()) }
    // 每次重组都顺手核对一次：App 从后台回到前台、或任何交互触发重组时能立刻纠正，
    // 不用等下面 30 秒的定时器
    val current = currentDate()
    SideEffect { if (current != today) today = current }
    LaunchedEffect(Unit) {
        while (true) {
            // 30 秒核对一次：桌面端收在托盘里没有重组，只能靠定时器跟上跨零点
            delay(30_000)
            val latest = currentDate()
            if (latest != today) today = latest
        }
    }
    return today
}

/**
 * 弹窗内容容器：按主窗口高度限高并允许滚动。
 *
 * AlertDialog 的内容区不会自动滚动，桌面窗口不是全屏时，表单底部的按钮会被裁掉
 * （记录喝水、选择时间、通知水量等页面都踩过）。统一用这个容器包一层。
 *
 * 注意：不能在这里读 LocalWindowInfo——对话框是独立窗口，尺寸由内容决定，会形成循环约束。
 * 主窗口高度由调用方（App 的 BoxWithConstraints）传进来，默认值只用于没有上下文的场景。
 */
@Composable
fun DialogScrollableContent(
    windowHeight: Dp = 720.dp,
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 260dp 留给弹窗标题、按钮和系统留白；再矮也保留 120dp 可滚动区域
    val maxHeight = (windowHeight - 260.dp).coerceAtLeast(120.dp)
    Column(
        modifier = modifier
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * 统一纸面卡片：纸面底色 + 极浅描边，不带阴影，靠留白和描边形成层次。
 * 需要更强的层次时，由外层自己加 offset 或 surface。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(AppDimens.cardRadius),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = AppDimens.cardBorderAlpha),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** 分区小标题：统一使用主色的 labelLarge，左侧留 4dp 与卡片圆角对齐 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp),
    )
}

/** 带标题的分区卡片 */
@Composable
fun AppSection(
    title: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(title)
        Spacer(Modifier.height(8.dp))
        AppCard(contentPadding = contentPadding, content = content)
    }
}

/**
 * 全 App 统一的选项芯片，替代 Material3 FilterChip。
 *
 * FilterChip 在桌面端 hover 时由 M3 状态层叠加出「灰底 + 发白文字」的观感
 * （深色主题尤甚），且不同主题下对比度不受控。这里改成自行控制配色：
 * 选中=主色容器底 + 深字，未选中=次级容器底 + 深字，hover 只做轻微主色着色，
 * 不使用水波纹，避免鼠标经过时文字和背景互相「打架」。
 */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    val active = enabled && (hovered || pressed)

    val containerColor = when {
        !enabled -> colors.surfaceVariant.copy(alpha = 0.45f)
        selected -> colors.primaryContainer
        active -> colors.primaryContainer.copy(alpha = 0.45f)
        else -> colors.surfaceVariant.copy(alpha = 0.72f)
    }
    val labelColor = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.45f)
        selected -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    val borderColor = when {
        !enabled -> colors.outlineVariant.copy(alpha = 0.45f)
        selected -> colors.primary.copy(alpha = 0.38f)
        else -> colors.outlineVariant.copy(alpha = 0.85f)
    }

    Surface(
        modifier = modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        ),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
        )
    }
}

/**
 * 可点击 + 按下轻微回弹。全 App 的卡片、行、按钮统一用它代替裸 clickable，
 * 让触觉反馈保持一致，而不是只有 Material 水波纹。
 */
@Composable
fun Modifier.pressClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "press-scale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * 首屏分段入场：淡入 + 从下方轻推上来。
 * index 越小越早出现，用来给首页的三个层级排出节奏。
 */
@Composable
fun EnterFromBottom(
    index: Int = 0,
    modifier: Modifier = Modifier,
    distance: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index.coerceIn(0, 8) * AppMotion.stagger.toLong())
        shown = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 380),
        label = "enter-alpha",
    )
    val rise by animateDpAsState(
        targetValue = if (shown) 0.dp else distance,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "enter-rise",
    )
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .offset(y = rise),
    ) {
        content()
    }
}
