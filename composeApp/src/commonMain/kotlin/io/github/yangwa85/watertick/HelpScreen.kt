package io.github.yangwa85.watertick

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.reminder.ReminderPermissionCheck
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.reminder.checkReminderPermissions
import io.github.yangwa85.watertick.sync.SyncPhase
import io.github.yangwa85.watertick.sync.SyncUiState

/**
 * App 内的使用指南：上面的「使用自检」逐项检查提醒与同步链路，
 * 下面是可展开的教程主题，内容与项目根目录的《使用教程.md》保持一致。
 */
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    reminderSettings: ReminderSettings,
    todayTotalMl: Int,
    dailyGoalMl: Int,
    syncState: SyncUiState,
) {
    val permission by produceState<ReminderPermissionCheck?>(
        initialValue = null,
    ) {
        value = checkReminderPermissions()
    }
    val expanded = remember { mutableStateOf(setOf<String>()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Spacer(Modifier.width(4.dp))
                Column {
                    Text("使用指南", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "教程 + 一键自检",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Text(
                "先看自检确认提醒和同步都正常，再按需展开下面的教程。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            HelpCheckCard(
                reminderSettings = reminderSettings,
                permission = permission,
                syncState = syncState,
                todayTotalMl = todayTotalMl,
                dailyGoalMl = dailyGoalMl,
            )
        }
        items(helpTopics.size) { index ->
            val topic = helpTopics[index]
            val isOpen = topic.title in expanded.value
            HelpTopicCard(
                title = topic.title,
                isOpen = isOpen,
                onToggle = {
                    expanded.value = if (isOpen) {
                        expanded.value - topic.title
                    } else {
                        expanded.value + topic.title
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topic.points.forEach { point -> HelpPoint(point) }
                }
            }
        }
        item {
            Text(
                "更完整的说明见项目里的《使用教程.md》。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HelpCheckCard(
    reminderSettings: ReminderSettings,
    permission: ReminderPermissionCheck?,
    syncState: SyncUiState,
    todayTotalMl: Int,
    dailyGoalMl: Int,
) {
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("使用自检", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HelpCheckRow(
                label = "提醒已开启",
                ok = reminderSettings.enabled,
                okText = "提醒计划生效中",
                badText = "关闭中，去「提醒」页打开开关",
            )
            HelpCheckRow(
                label = "本机会提醒",
                ok = reminderSettings.localEnabled,
                okText = "本机到点会弹通知",
                badText = "已关闭（多设备分工时可保持关闭）",
                neutralWhenOff = true,
            )
            HelpCheckRow(
                label = "通知权限",
                ok = permission?.notificationsAllowed,
                okText = "已允许弹通知",
                badText = "去系统设置允许通知，否则提醒看不到",
            )
            HelpCheckRow(
                label = "精确闹钟",
                ok = permission?.exactAlarmAllowed,
                okText = "提醒可以准点触发",
                badText = "去系统设置授予，否则提醒可能延迟",
            )
            when (syncState.phase) {
                SyncPhase.IDLE, SyncPhase.SYNCING -> HelpCheckRow(
                    label = "云同步",
                    ok = true,
                    okText = syncState.label,
                    badText = "",
                )

                SyncPhase.DISABLED -> HelpCheckRow(
                    label = "云同步",
                    ok = null,
                    okText = "未开启（可选）：配置后手机和电脑记录互通",
                    badText = "",
                )

                SyncPhase.FAILED -> HelpCheckRow(
                    label = "云同步",
                    ok = false,
                    okText = "",
                    badText = syncState.message ?: "同步失败，去「多设备 → 云同步」查看原因",
                )
            }
            HelpCheckRow(
                label = "今天已记录",
                ok = todayTotalMl > 0,
                okText = "已喝 $todayTotalMl ml（目标 $dailyGoalMl ml）",
                badText = "今天还没有记录，点首页 ＋ 记一杯",
            )
        }
    }
}

@Composable
private fun HelpCheckRow(
    label: String,
    ok: Boolean?,
    okText: String,
    badText: String,
    neutralWhenOff: Boolean = false,
) {
    val resolved = if (neutralWhenOff && ok == false) null else ok
    val (icon, tint) = when (resolved) {
        true -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.secondary
        false -> Icons.Rounded.Error to MaterialTheme.colorScheme.error
        null -> Icons.Rounded.HelpOutline to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val detail = when (resolved) {
        true -> okText
        false -> badText
        null -> if (neutralWhenOff) badText else "检测中…"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                detail,
                style = MaterialTheme.typography.labelMedium,
                color = if (resolved == false) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun HelpTopicCard(
    title: String,
    isOpen: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val arrow by animateFloatAsState(
        targetValue = if (isOpen) 180f else 0f,
        animationSpec = tween(200),
        label = "help-arrow",
    )
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.cardRadius)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
        ),
        shape = RoundedCornerShape(AppDimens.cardRadius),
    ) {
        Column(Modifier.clickable(onClick = onToggle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isOpen) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).rotate(arrow),
                )
            }
            AnimatedVisibility(
                visible = isOpen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun HelpPoint(point: String) {
    Row {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            point,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private data class HelpTopic(val title: String, val points: List<String>)

private val helpTopics = listOf(
    HelpTopic(
        "快速上手",
        listOf(
            "① 记一杯：首页点 ＋，默认 100 ml，可调或选 200 / 250 / 350",
            "② 设目标：我的 → 饮水 → 每日目标（默认 2000 ml）",
            "③ 开提醒：提醒页打开「下次提醒」开关，选间隔或定时模式",
            "④ 验证：本机通知 → 测试 5 秒后提醒，能看到通知就说明链路正常",
        ),
    ),
    HelpTopic(
        "记录与撤销",
        listOf(
            "记录时间默认「现在」，也可以补记刚才喝的时间",
            "记录后底部出现「已记录 · 撤销」，4 秒内点撤销即可撤回",
            "最近一次用的饮品和容量会被记住，下次默认选中",
            "删除记录在历史页操作，删除也会同步到其他设备",
        ),
    ),
    HelpTopic(
        "提醒设置要点",
        listOf(
            "间隔模式：每 15–180 分钟提醒一次；「喝水后重新计时」避免刚喝完就提醒",
            "计划 / 进度 / 定时三种模式可以随时切换",
            "开始 / 结束时间和适用星期之外不提醒",
            "智能免打扰：达成目标后停止、饮水后静音、午休免打扰，三项独立",
            "权限不齐时提醒会被系统拦截：按提醒页「权限检查」逐项处理",
        ),
    ),
    HelpTopic(
        "电脑端使用",
        listOf(
            "关掉窗口不会退出：收进托盘继续按计划提醒",
            "托盘菜单可以直接记录 100 / 200 / 300 ml，不用打开窗口",
            "双击托盘图标重新打开窗口；要彻底退出选托盘菜单的「退出」",
            "上班建议：到工位打开 App 后最小化，下班再退出",
        ),
    ),
    HelpTopic(
        "云同步（坚果云）",
        listOf(
            "① 坚果云网页版 → 账户信息 → 安全选项 → 添加应用密码",
            "② 坚果云「我的文件」里新建文件夹 HeShui",
            "③ App 里填：账号、应用密码、同步密码（所有设备一致）、文件夹 HeShui",
            "④ 电脑端填同一套账号和应用密码、同一个同步密码",
            "数据先加密再上传，云盘里看不到内容；应用密码可随时吊销",
        ),
    ),
    HelpTopic(
        "多设备提醒",
        listOf(
            "一台设备弹出提醒后，其他设备到点会自动跳过同一轮提醒",
            "查询超时或离线时照常提醒：宁可偶尔重复，也不漏提醒",
            "「在此设备提醒」开关只影响本机，比如上班时关掉手机端",
            "「暂停今天」也只暂停当前设备，不影响其他设备",
        ),
    ),
    HelpTopic(
        "常见问题",
        listOf(
            "同步失败先看状态卡的错误文案：密码错误 / 文件夹不存在 / 网络不可用",
            "同步密码忘了：云盘删掉 sync 文件夹（旧版为 heshui-sync-v1.bin）再同步一次即可按新密码重建",
            "提醒没响：检查时段、星期、免打扰和系统权限",
            "桌面图标显示旧的：重启一次桌面即可刷新",
        ),
    ),
)
