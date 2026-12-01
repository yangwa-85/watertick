package io.github.yangwa85.watertick

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 桌面小部件说明页。
 * 先用和真实小部件一致的示意让用户看懂，再给“一键添加”和所有桌面都通用的手动步骤。
 */
@Composable
fun WidgetGalleryScreen(onBack: () -> Unit) {
    val pinSupported = remember { isHomeWidgetPinSupported() }
    var feedback by remember { mutableStateOf<Pair<HomeWidgetKind, Boolean>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { WidgetGalleryHeader(onBack = onBack) }
        item {
            Text(
                "小部件不需要额外权限，也不要求 App 一直开着：数据来自本机数据库，桌面会自行刷新。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(HomeWidgetKind.entries) { kind ->
            WidgetStyleCard(
                kind = kind,
                pinSupported = pinSupported,
                feedback = feedback?.takeIf { it.first == kind }?.second,
                onAdd = {
                    val requested = requestHomeWidgetPin(kind)
                    feedback = kind to requested
                },
            )
        }
        item { WidgetManualSteps() }
    }
}

@Composable
private fun WidgetGalleryHeader(onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
        }
        Spacer(Modifier.width(4.dp))
        Column {
            Text("桌面小部件", style = MaterialTheme.typography.headlineSmall)
            Text(
                "把今天的水位放在桌面",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WidgetStyleCard(
    kind: HomeWidgetKind,
    pinSupported: Boolean,
    feedback: Boolean?,
    onAdd: () -> Unit,
) {
    AppCard(contentPadding = PaddingValues(14.dp)) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            WidgetPreview(
                kind = kind,
                modifier = if (kind == HomeWidgetKind.RING) {
                    Modifier.size(148.dp)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(kind.previewAspect)
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(kind.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    kind.summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    kind.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (pinSupported) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth().height(42.dp),
                shape = RoundedCornerShape(13.dp),
            ) {
                Text("添加到桌面")
            }
        }
        if (feedback != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (feedback) {
                    "已请求系统添加。如果桌面没有出现，请按页面底部的手动步骤添加。"
                } else {
                    "当前桌面不支持应用内添加，请按页面底部的手动步骤添加。"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (feedback) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun WidgetManualSteps() {
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Text("手动添加（所有桌面都适用）", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        StepLine("1", "回到桌面，长按空白处")
        StepLine("2", "点「小部件」或「添加小部件」")
        StepLine("3", "找到「喝水」，选择要放的样式")
        Spacer(Modifier.height(10.dp))
        Text(
            "部分系统（例如小米桌面）不响应应用内的“添加到桌面”，用上面的步骤一样可以放上去。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StepLine(index: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                index,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private val HomeWidgetKind.previewAspect: Float
    get() = when (this) {
        HomeWidgetKind.RING -> 1f
        HomeWidgetKind.OVERVIEW -> 2f
        HomeWidgetKind.RECORDS -> 4f / 3f
        HomeWidgetKind.QUICK -> 4f
    }

private val HomeWidgetKind.previewDesignWidth: Dp
    get() = if (this == HomeWidgetKind.RING) 180.dp else 360.dp

/**
 * 和真实 RemoteViews 一一对应的示意图。
 * 按设计宽度等比缩放：宽度变了，字号和间距一起变，不会出现文字错位。
 */
@Composable
private fun WidgetPreview(kind: HomeWidgetKind, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val outline = MaterialTheme.colorScheme.outlineVariant
    val cardShape = RoundedCornerShape(18.dp)

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = modifier
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, outline.copy(alpha = 0.75f), cardShape),
    ) {
        val scale = (maxWidth / kind.previewDesignWidth).coerceIn(0.25f, 1.6f)
        fun d(value: Int): Dp = value.dp * scale
        // 示意按设计比例缩放：抵消系统字体缩放，避免小图里的文字被放大后溢出
        fun t(value: Int) = (value.sp / fontScale) * scale

        CompositionLocalProvider(LocalTextStyle provides TextStyle.Default) {
            when (kind) {
                HomeWidgetKind.RING -> Column(
                    modifier = Modifier.fillMaxSize().padding(d(12)),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("今天", fontSize = t(12), color = muted)
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(d(12)),
                        )
                    }
                    Spacer(Modifier.height(d(4)))
                    Text(
                        "62%",
                        fontSize = t(34),
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    Text("1,250 / 2,000 ml", fontSize = t(12), color = muted)
                    Spacer(Modifier.height(d(8)))
                    PreviewBar(
                        ratio = 0.62f,
                        height = d(5),
                        accent = accent,
                        track = outline.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.height(d(6)))
                    Text("还差 750 ml", fontSize = t(11), color = muted)
                }

                HomeWidgetKind.OVERVIEW -> Column(
                    modifier = Modifier.fillMaxSize().padding(d(12)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("今天喝水", fontSize = t(13), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("下次提醒 15:30", fontSize = t(11), color = muted)
                    }
                    Spacer(Modifier.height(d(6)))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("62%", fontSize = t(34), fontWeight = FontWeight.Bold, color = accent)
                        Spacer(Modifier.width(d(8)))
                        Text("1,250 / 2,000 ml", fontSize = t(13), color = muted)
                    }
                    Spacer(Modifier.weight(1f))
                    PreviewBar(
                        ratio = 0.62f,
                        height = d(6),
                        accent = accent,
                        track = outline.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.height(d(8)))
                    Row(horizontalArrangement = Arrangement.spacedBy(d(6))) {
                        listOf("100 ml", "200 ml", "300 ml").forEach { label ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(d(26))
                                    .clip(RoundedCornerShape(d(13)))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, outline.copy(alpha = 0.8f), RoundedCornerShape(d(13))),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, fontSize = t(11), color = accent)
                            }
                        }
                    }
                }

                HomeWidgetKind.RECORDS -> Column(
                    modifier = Modifier.fillMaxSize().padding(d(12)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("今日喝水", fontSize = t(14), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("62%", fontSize = t(16), fontWeight = FontWeight.Bold, color = accent)
                    }
                    Spacer(Modifier.height(d(6)))
                    PreviewBar(
                        ratio = 0.62f,
                        height = d(6),
                        accent = accent,
                        track = outline.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.height(d(6)))
                    listOf(
                        Triple("14:20", "白水", "250 ml"),
                        Triple("11:05", "咖啡", "200 ml"),
                        Triple("09:12", "白水", "350 ml"),
                        Triple("08:30", "水", "150 ml"),
                    ).forEach { (time, drink, amount) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = d(4)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(time, fontSize = t(11), color = muted, modifier = Modifier.width(d(44)))
                            Text(drink, fontSize = t(12))
                            Spacer(Modifier.weight(1f))
                            Text(amount, fontSize = t(12), fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "查看全部 ›",
                        fontSize = t(11),
                        color = accent,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HomeWidgetKind.QUICK -> Row(
                    modifier = Modifier.fillMaxSize().padding(d(12)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(d(14)),
                    )
                    Spacer(Modifier.width(d(6)))
                    Text("已喝 1,250 ml", fontSize = t(13), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(d(6))) {
                        listOf("+100", "+200", "+300").forEach { label ->
                            Box(
                                modifier = Modifier
                                    .height(d(24))
                                    .clip(RoundedCornerShape(d(12)))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, outline.copy(alpha = 0.8f), RoundedCornerShape(d(12)))
                                    .padding(horizontal = d(8)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, fontSize = t(10), color = accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewBar(ratio: Float, height: Dp, accent: Color, track: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(ratio)
                .clip(CircleShape)
                .background(accent),
        )
    }
}
