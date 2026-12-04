package io.github.yangwa85.watertick

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yangwa85.watertick.reminder.DefaultNotificationAmounts
import io.github.yangwa85.watertick.reminder.DrinkingPlan
import io.github.yangwa85.watertick.reminder.DrinkingPlanSlot
import io.github.yangwa85.watertick.reminder.EnsureReminderNotificationPermission
import io.github.yangwa85.watertick.reminder.PlanIntervals
import io.github.yangwa85.watertick.reminder.MAX_NOTIFICATION_AMOUNT_BUTTONS
import io.github.yangwa85.watertick.reminder.ProgressReminderPercentages
import io.github.yangwa85.watertick.reminder.ReminderAlarmScheduler
import io.github.yangwa85.watertick.reminder.ReminderChannelCheck
import io.github.yangwa85.watertick.reminder.ReminderMode
import io.github.yangwa85.watertick.reminder.ReminderPermissionCheck
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.reminder.SnoozeOptions
import io.github.yangwa85.watertick.reminder.areRemindersNotificationsAllowed
import io.github.yangwa85.watertick.reminder.canScheduleExactReminders
import io.github.yangwa85.watertick.reminder.checkReminderPermissions
import io.github.yangwa85.watertick.reminder.openAutoStartSettings
import io.github.yangwa85.watertick.reminder.openBatteryOptimizationSettings
import io.github.yangwa85.watertick.reminder.openReminderChannelSettings
import io.github.yangwa85.watertick.reminder.openReminderNotificationSettings
import io.github.yangwa85.watertick.reminder.reminderPermissionSettingsSupported
import io.github.yangwa85.watertick.reminder.requestExactReminderPermission
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private enum class TimeField { START, END, ADD_FIXED, LUNCH_START, LUNCH_END }

private val weekdayLabels = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun ReminderScreen(
    initialSettings: ReminderSettings,
    nextReminderAtEpochMillis: Long?,
    dailyGoalMl: Int,
    onSettingsChanged: (ReminderSettings) -> Unit,
    windowHeight: Dp = 720.dp,
) {
    val todayEpochDay = rememberToday().toEpochDays().toLong()
    // 计划状态跟随 initialSettings（即数据库/云端的最新值）：
    // 重新进入页面时不恢复旧的内存状态，避免把其他设备同步来的计划覆盖掉
    var enabled by remember(initialSettings) { mutableStateOf(initialSettings.enabled) }
    var pausedToday by remember(initialSettings) {
        mutableStateOf(initialSettings.pausedOnEpochDay == todayEpochDay)
    }
    var mode by remember(initialSettings) { mutableStateOf(initialSettings.mode) }
    var planInterval by remember(initialSettings) { mutableStateOf(initialSettings.planIntervalMinutes) }
    var planTimes by remember(initialSettings) { mutableStateOf(initialSettings.planTimes) }
    var editingPlanIndex by remember { mutableStateOf<Int?>(null) }
    var intervalMinutes by remember(initialSettings) { mutableStateOf(initialSettings.intervalMinutes) }
    var progressPercent by remember(initialSettings) { mutableStateOf(initialSettings.progressPercent) }
    var resetAfterDrink by remember(initialSettings) { mutableStateOf(initialSettings.resetAfterDrink) }
    var stopAtGoal by remember(initialSettings) { mutableStateOf(initialSettings.stopAtGoal) }
    var quietAfterDrink by remember(initialSettings) { mutableStateOf(initialSettings.quietAfterDrink) }
    var lunchQuiet by remember(initialSettings) { mutableStateOf(initialSettings.lunchQuiet) }
    var lunchStart by remember(initialSettings) { mutableStateOf(initialSettings.lunchStartMinutes) }
    var lunchEnd by remember(initialSettings) { mutableStateOf(initialSettings.lunchEndMinutes) }
    var localEnabled by remember(initialSettings) { mutableStateOf(initialSettings.localEnabled) }
    var notificationAmounts by remember(initialSettings) { mutableStateOf(initialSettings.notificationAmounts) }
    var snoozeMinutes by remember(initialSettings) { mutableStateOf(initialSettings.snoozeMinutes) }
    var showPreview by rememberSaveable { mutableStateOf(false) }
    // 测试提醒：点击后倒数 5 秒，明确告诉用户什么时候会弹，期间不能重复点击
    var testCountdown by remember { mutableIntStateOf(0) }
    LaunchedEffect(testCountdown > 0) {
        while (testCountdown > 0) {
            delay(1000)
            testCountdown--
        }
    }
    var showNotificationAmountsDialog by rememberSaveable { mutableStateOf(false) }
    var activeStart by remember(initialSettings) { mutableStateOf(initialSettings.activeStartMinutes) }
    var activeEnd by remember(initialSettings) { mutableStateOf(initialSettings.activeEndMinutes) }
    var timeField by remember { mutableStateOf<TimeField?>(null) }
    var selectedDays by remember(initialSettings) { mutableStateOf(initialSettings.selectedDays) }
    var fixedTimes by remember(initialSettings) { mutableStateOf(initialSettings.fixedTimes) }
    var showChannelSettingsHint by rememberSaveable { mutableStateOf(false) }
    // 提醒方式默认折叠：只显示当前模式，避免一进来就被四种规则分散注意
    var showModeSelector by rememberSaveable { mutableStateOf(false) }
    // 非核心设置默认折叠，标题行直接显示当前状态
    var showSmartQuiet by rememberSaveable { mutableStateOf(false) }
    var showLocalNotification by rememberSaveable { mutableStateOf(false) }
    var showPermissionCheck by rememberSaveable { mutableStateOf(false) }
    var showTimelySetup by rememberSaveable { mutableStateOf(false) }
    var timelySetupShown by rememberSaveable { mutableStateOf(false) }

    EnsureReminderNotificationPermission(enabled)

    LaunchedEffect(
        enabled,
        pausedToday,
        mode,
        planInterval,
        planTimes,
        intervalMinutes,
        progressPercent,
        resetAfterDrink,
        stopAtGoal,
        quietAfterDrink,
        lunchQuiet,
        lunchStart,
        lunchEnd,
        localEnabled,
        notificationAmounts,
        snoozeMinutes,
        activeStart,
        activeEnd,
        selectedDays,
        fixedTimes,
    ) {
        val settings = ReminderSettings(
            enabled = enabled,
            mode = mode,
            planIntervalMinutes = planInterval,
            planTimes = planTimes,
            intervalMinutes = intervalMinutes,
            progressPercent = progressPercent,
            resetAfterDrink = resetAfterDrink,
            stopAtGoal = stopAtGoal,
            quietAfterDrink = quietAfterDrink,
            lunchQuiet = lunchQuiet,
            lunchStartMinutes = lunchStart,
            lunchEndMinutes = lunchEnd,
            localEnabled = localEnabled,
            notificationAmounts = notificationAmounts,
            snoozeMinutes = snoozeMinutes,
            activeStartMinutes = activeStart,
            activeEndMinutes = activeEnd,
            selectedDays = selectedDays,
            fixedTimes = fixedTimes.sorted(),
            pausedOnEpochDay = if (pausedToday) todayEpochDay else null,
        )
        // 首帧与远程合并后的状态和 initialSettings 一致时不回写，
        // 避免旧内存状态覆盖刚从其他设备同步来的计划
        if (settings != initialSettings) {
            onSettingsChanged(settings)
        }
    }

    val exactReminderAllowed by produceState(initialValue = canScheduleExactReminders()) {
        if (value == null) return@produceState
        while (true) {
            delay(2500)
            value = canScheduleExactReminders()
        }
    }
    val notificationsAllowed by produceState(initialValue = areRemindersNotificationsAllowed()) {
        if (value == null) return@produceState
        while (true) {
            delay(2500)
            value = areRemindersNotificationsAllowed()
        }
    }
    // 第一次开启提醒时，如果精确闹钟没授权，主动引导一次
    LaunchedEffect(enabled, exactReminderAllowed) {
        if (enabled && exactReminderAllowed == false && !timelySetupShown) {
            timelySetupShown = true
            showTimelySetup = true
        }
    }

    val nextLabel = when {
        !enabled -> "未开启"
        pausedToday -> "今天已暂停"
        nextReminderAtEpochMillis == null -> "暂无后续提醒"
        else -> formatNextReminder(nextReminderAtEpochMillis)
    }
    val planSlots = remember(
        mode,
        planInterval,
        planTimes,
        dailyGoalMl,
        activeStart,
        activeEnd,
        lunchQuiet,
        lunchStart,
        lunchEnd,
    ) {
        DrinkingPlan.slots(
            settings = ReminderSettings(
                planIntervalMinutes = planInterval,
                planTimes = planTimes,
                activeStartMinutes = activeStart,
                activeEndMinutes = activeEnd,
                lunchQuiet = lunchQuiet,
                lunchStartMinutes = lunchStart,
                lunchEndMinutes = lunchEnd,
            ),
            dailyGoalMl = dailyGoalMl,
        )
    }
    val modeLabel = when (mode) {
        ReminderMode.PLAN -> "喝水计划"
        ReminderMode.INTERVAL -> "间隔提醒"
        ReminderMode.PROGRESS -> "进度提醒"
        ReminderMode.FIXED -> "定时提醒"
    }
    val ruleSummary = when (mode) {
        ReminderMode.PLAN -> "全天 ${planSlots.size} 杯 · 目标 $dailyGoalMl ml"
        ReminderMode.INTERVAL -> "每 $intervalMinutes 分钟 · ${formatMinuteOfDay(activeStart)}–${formatMinuteOfDay(activeEnd)}"
        ReminderMode.PROGRESS -> "每 $progressPercent% 进度 · ${formatMinuteOfDay(activeStart)}–${formatMinuteOfDay(activeEnd)}"
        ReminderMode.FIXED -> "固定时间 · ${fixedTimes.size} 个提醒点"
    }
    val quietCount = listOf(stopAtGoal, quietAfterDrink, lunchQuiet).count { it }
    val quietSummary = if (quietCount == 0) "未启用" else "$quietCount 项已开启"
    val localSummary = if (localEnabled) {
        notificationAmounts.joinToString("/") + " ml"
    } else {
        "已关闭"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { PageHeader(title = "提醒", subtitle = "到点提醒，记录后自动重排") }

        item {
            ReminderSummary(
                enabled = enabled,
                paused = pausedToday,
                nextLabel = nextLabel,
                summary = ruleSummary,
                onEnabledChange = { enabled = it },
                onPauseToggle = { pausedToday = !pausedToday },
            )
        }

        if (enabled && notificationsAllowed == false) {
            item {
                NotificationPermissionBanner(
                    onOpenSettings = ::openReminderNotificationSettings,
                )
            }
        }

        if (enabled && exactReminderAllowed == false) {
            item {
                ExactReminderBanner(onRequestPermission = ::requestExactReminderPermission)
            }
        }

        item {
            ReminderSection("提醒规则") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                        // 提醒方式折叠：默认只显示当前模式，点标题行才展开切换
                        ReminderActionRow(
                            title = "提醒方式",
                            value = modeLabel,
                            onClick = { showModeSelector = !showModeSelector },
                        )
                        if (showModeSelector) {
                            ModeSelector(
                                selected = mode,
                                onSelect = {
                                    mode = it
                                    showModeSelector = false
                                },
                            )
                        }

                        if (!enabled) {
                            Text(
                                "开启提醒后，会按下面的安排到点通知你。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        when (mode) {
                            ReminderMode.PLAN -> {
                                PlanSettings(
                                    goalMl = dailyGoalMl,
                                    intervalMinutes = planInterval,
                                    slots = planSlots,
                                    isCustom = planTimes.isNotEmpty(),
                                    onIntervalChange = {
                                        planInterval = it
                                        // 改间隔视为重新生成计划
                                        planTimes = emptyList()
                                    },
                                    onEditSlot = { index -> editingPlanIndex = index },
                                    onResetPlan = { planTimes = emptyList() },
                                )
                            }
                            ReminderMode.INTERVAL -> {
                                IntervalControl(
                                    minutes = intervalMinutes,
                                    onChange = {
                                        intervalMinutes = (it / 15 * 15).coerceIn(15, 180)
                                    },
                                )
                                ReminderSwitchRow(
                                    title = "喝水后重新计时",
                                    subtitle = resetAfterDrinkHint(intervalMinutes),
                                    checked = resetAfterDrink,
                                    onCheckedChange = { resetAfterDrink = it },
                                )
                            }
                            ReminderMode.PROGRESS -> {
                                ProgressSelector(
                                    selected = progressPercent,
                                    onSelect = { progressPercent = it },
                                )
                            }
                            ReminderMode.FIXED -> {
                                FixedTimeEditor(
                                    times = fixedTimes,
                                    onAdd = { timeField = TimeField.ADD_FIXED },
                                    onRemove = { fixedTimes = fixedTimes - it },
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ReminderActionRow(
                            title = "开始时间",
                            value = formatMinuteOfDay(activeStart),
                            onClick = { timeField = TimeField.START },
                        )
                        ReminderActionRow(
                            title = "结束时间",
                            value = formatMinuteOfDay(activeEnd),
                            onClick = { timeField = TimeField.END },
                        )
                        WeekdaySelector(
                            selected = selectedDays,
                            onToggle = { day ->
                                selectedDays = if (day in selectedDays) {
                                    if (selectedDays.size == 1) selectedDays else selectedDays - day
                                } else {
                                    selectedDays + day
                                }
                            },
                        )
                    }
                }
        }

        if (enabled) {
            item {
                CollapsibleReminderSection(
                    title = "智能免打扰",
                    summary = quietSummary,
                    expanded = showSmartQuiet,
                    onToggle = { showSmartQuiet = !showSmartQuiet },
                ) {
                    ReminderSwitchRow(
                        title = "达成目标后停止",
                        subtitle = "完成每日目标后停止常规提醒",
                        checked = stopAtGoal,
                        onCheckedChange = { stopAtGoal = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ReminderSwitchRow(
                        title = "喝水后短暂静音",
                        subtitle = quietAfterDrinkHint(quietAfterDrink),
                        checked = quietAfterDrink,
                        onCheckedChange = { quietAfterDrink = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ReminderSwitchRow(
                        title = "午休免打扰",
                        subtitle = "${formatMinuteOfDay(lunchStart)}–${formatMinuteOfDay(lunchEnd)} 不提醒",
                        checked = lunchQuiet,
                        onCheckedChange = { lunchQuiet = it },
                    )
                    if (lunchQuiet) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        ReminderActionRow(
                            title = "午休开始",
                            value = formatMinuteOfDay(lunchStart),
                            onClick = { timeField = TimeField.LUNCH_START },
                        )
                        ReminderActionRow(
                            title = "午休结束",
                            value = formatMinuteOfDay(lunchEnd),
                            onClick = { timeField = TimeField.LUNCH_END },
                        )
                    }
                }
            }

            item {
                CollapsibleReminderSection(
                    title = "本机通知",
                    summary = localSummary,
                    expanded = showLocalNotification,
                    onToggle = { showLocalNotification = !showLocalNotification },
                ) {
                    ReminderSwitchRow(
                        title = "在此设备提醒",
                        subtitle = "只影响本机，不改变同步计划",
                        checked = localEnabled,
                        onCheckedChange = { localEnabled = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    ReminderActionRow(
                        title = "通知水量按钮",
                        value = notificationAmounts.joinToString(" / ") + " ml",
                        onClick = { showNotificationAmountsDialog = true },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SnoozeSelector(
                        selected = snoozeMinutes,
                        onSelect = { snoozeMinutes = it },
                    )
                    ReminderActionRow(
                        title = "通知铃声与振动",
                        value = "在系统设置中修改",
                        onClick = {
                            if (!openReminderChannelSettings()) showChannelSettingsHint = true
                        },
                    )
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistChip(
                            onClick = { showPreview = !showPreview },
                            label = { Text(if (showPreview) "收起预览" else "预览通知") },
                        )
                        AssistChip(
                            onClick = {
                                ReminderAlarmScheduler.scheduleNext(
                                    Clock.System.now().toEpochMilliseconds() + 5_000,
                                )
                                testCountdown = 5
                            },
                            enabled = testCountdown == 0,
                            label = {
                                Text(
                                    if (testCountdown > 0) {
                                        "已安排 · $testCountdown 秒后提醒"
                                    } else {
                                        "测试 5 秒后提醒"
                                    },
                                )
                            },
                        )
                    }
                    if (showPreview) {
                        ReminderPreview(amounts = notificationAmounts)
                    }
                }
            }
        }

        item {
            PermissionCheckSection(
                expanded = showPermissionCheck,
                onToggle = { showPermissionCheck = !showPermissionCheck },
                onOpenNotificationSettings = ::openReminderNotificationSettings,
                onRequestExactPermission = ::requestExactReminderPermission,
            )
        }
    }

    if (showNotificationAmountsDialog) {
        NotificationAmountsDialog(
            initialAmounts = notificationAmounts,
            onDismiss = { showNotificationAmountsDialog = false },
            onConfirm = { amounts ->
                notificationAmounts = amounts
                showNotificationAmountsDialog = false
            },
            windowHeight = windowHeight,
        )
    }

    if (showChannelSettingsHint) {
        AlertDialog(
            onDismissRequest = { showChannelSettingsHint = false },
            title = { Text("通知声音") },
            text = { Text("当前平台没有系统通知渠道设置，桌面端提醒由系统通知接管。") },
            confirmButton = {
                TextButton(onClick = { showChannelSettingsHint = false }) {
                    Text("知道了")
                }
            },
        )
    }

    // 锁屏后提醒不准时，基本都是精确闹钟/电池优化/自启动三项没放开
    if (showTimelySetup) {
        AlertDialog(
            onDismissRequest = { showTimelySetup = false },
            title = { Text("让提醒准时到达") },
            text = {
                Text(
                    "系统默认会限制后台闹钟，锁屏后提醒可能被推迟。建议一次做完这三步：\n\n" +
                        "1. 允许「闹钟和提醒」权限\n" +
                        "2. 允许应用在后台运行（忽略电池优化）\n" +
                        "3. 在自启动管理里允许本应用\n\n" +
                        "国产手机（小米、华为、OPPO、vivo 等）尤其需要第 3 步。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        requestExactReminderPermission()
                        showTimelySetup = false
                    },
                ) {
                    Text("去允许")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimelySetup = false }) {
                    Text("稍后")
                }
            },
        )
    }

    val initialMinute = when (timeField) {
        TimeField.START -> activeStart
        TimeField.END -> activeEnd
        TimeField.LUNCH_START -> lunchStart
        TimeField.LUNCH_END -> lunchEnd
        else -> nextSuggestedTime(
            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
            fixedTimes,
        )
    }
    timeField?.let { field ->
        TimePickerDialog(
            title = when (field) {
                TimeField.START -> "选择开始时间"
                TimeField.END -> "选择结束时间"
                TimeField.LUNCH_START -> "选择午休开始"
                TimeField.LUNCH_END -> "选择午休结束"
                TimeField.ADD_FIXED -> "添加提醒时间"
            },
            initialHour = initialMinute / 60,
            initialMinute = initialMinute % 60,
            windowHeight = windowHeight,
            onDismiss = { timeField = null },
            onConfirm = { hour, minute ->
                val value = hour * 60 + minute
                when (field) {
                    TimeField.START -> activeStart = value
                    TimeField.END -> activeEnd = value
                    TimeField.LUNCH_START -> lunchStart = value
                    TimeField.LUNCH_END -> lunchEnd = value
                    TimeField.ADD_FIXED -> fixedTimes = (fixedTimes + value).distinct().sorted()
                }
                timeField = null
            },
        )
    }

    // 调整计划里某一杯的时间：第一次修改会把自动计划固化成自定义计划
    editingPlanIndex?.let { index ->
        val current = planSlots.getOrNull(index)?.minuteOfDay ?: (7 * 60)
        TimePickerDialog(
            title = "调整第 ${index + 1} 杯时间",
            initialHour = current / 60,
            initialMinute = current % 60,
            windowHeight = windowHeight,
            onDismiss = { editingPlanIndex = null },
            onConfirm = { hour, minute ->
                val value = hour * 60 + minute
                val base = planSlots.map { it.minuteOfDay }.toMutableList()
                if (index in base.indices) base[index] = value
                planTimes = base.distinct().sorted()
                editingPlanIndex = null
            },
        )
    }
}

@Composable
private fun NotificationPermissionBanner(onOpenSettings: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "通知权限未开启",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    "系统不会显示喝水提醒，请在通知设置中允许",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f),
                )
            }
            TextButton(onClick = onOpenSettings) {
                Text("去设置")
            }
        }
    }
}

@Composable
private fun ExactReminderBanner(onRequestPermission: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "精确提醒未开启",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    "系统可能延后通知，授权后会在准点触发",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f),
                )
            }
            TextButton(onClick = onRequestPermission) {
                Text("去授权")
            }
        }
    }
}

@Composable
private fun ReminderSummary(
    enabled: Boolean,
    paused: Boolean,
    nextLabel: String,
    summary: String,
    onEnabledChange: (Boolean) -> Unit,
    onPauseToggle: () -> Unit,
) {
    val onHero = MaterialTheme.colorScheme.onPrimary
    val detailColor = if (enabled) onHero.copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.heroRadius),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = if (enabled) null else BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (enabled) {
                        // 主色到青色的斜向渐变，让提醒卡像一块透光的水面
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                lerp(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary,
                                    0.55f,
                                ),
                            ),
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
                                MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
                            ),
                        )
                    },
                ),
        ) {
            if (enabled) {
                // 右上角两圈极淡的水光，避免大面积纯色显得平
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.07f),
                        radius = size.width * 0.42f,
                        center = Offset(size.width * 0.94f, size.height * 0.02f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = size.width * 0.26f,
                        center = Offset(size.width * 0.94f, size.height * 0.02f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 1.dp.toPx(),
                        ),
                    )
                }
            }
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (paused) "今日提醒" else "下次提醒",
                            style = MaterialTheme.typography.labelSmall,
                            color = detailColor,
                        )
                        Text(
                            nextLabel,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (enabled) onHero else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = detailColor,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                }
                if (enabled) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = onHero.copy(alpha = 0.14f))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (paused) "今天不会发送提醒" else "提醒计划保存在本机",
                            style = MaterialTheme.typography.bodyMedium,
                            color = detailColor,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = onPauseToggle,
                            colors = ButtonDefaults.textButtonColors(contentColor = onHero),
                        ) {
                            Text(if (paused) "恢复今天" else "暂停今天")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppSection(title = title, content = content)
}

/** 可折叠的设置区块：标题行常驻并显示状态摘要，点一下展开/收起内容 */
@Composable
private fun CollapsibleReminderSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    summaryIsError: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = tween(AppMotion.quick),
        label = "collapsible-arrow",
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppDimens.panelRadius))
                .pressClick(pressedScale = 0.99f, onClick = onToggle),
            color = MaterialTheme.colorScheme.surface.copy(alpha = AppDimens.cardAlpha),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = AppDimens.cardBorderAlpha),
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (summaryIsError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(arrowRotation),
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = tween(240),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(180, delayMillis = 40)),
            exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(tween(120)),
        ) {
            AppCard(content = content)
        }
    }
}

@Composable
private fun ModeSelector(selected: ReminderMode, onSelect: (ReminderMode) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f),
    ) {
        Row(modifier = Modifier.padding(4.dp)) {
            listOf(
                ReminderMode.PLAN to "计划",
                ReminderMode.INTERVAL to "间隔",
                ReminderMode.PROGRESS to "进度",
                ReminderMode.FIXED to "定时",
            ).forEach { (mode, label) ->
                val active = selected == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.surface
                            else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .clickable { onSelect(mode) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 计划模式的设置区：按目标水量自动排出全天喝水时间点，
 * 用户只需要选「每次喝多少」，其余交给计划。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanSettings(
    goalMl: Int,
    intervalMinutes: Int,
    slots: List<DrinkingPlanSlot>,
    isCustom: Boolean,
    onIntervalChange: (Int) -> Unit,
    onEditSlot: (Int) -> Unit,
    onResetPlan: () -> Unit,
) {
    val perCup = if (slots.isEmpty()) 0 else slots.sumOf { it.amountMl } / slots.size
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "多久提醒一次",
            style = MaterialTheme.typography.bodyLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PlanIntervals.forEach { minutes ->
                ChoiceChip(
                    selected = intervalMinutes == minutes,
                    onClick = { onIntervalChange(minutes) },
                    label = "$minutes 分钟",
                )
            }
        }
        Text(
            "目标 $goalMl ml 排成 ${slots.size} 杯，平均每杯约 $perCup ml；" +
                "起床后第一杯略多、睡前最后一杯略少，喝够就停。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (slots.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "今天的时间表",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.weight(1f))
                if (isCustom) {
                    TextButton(
                        onClick = onResetPlan,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("恢复默认", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Text(
                        "点时间可调整",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            slots.forEachIndexed { index, slot ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onEditSlot(index) }
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        formatMinuteOfDay(slot.minuteOfDay),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${slot.amountMl} ml",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 参考权威建议，让默认值有依据
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        ) {
            Text(
                "参考《中国居民膳食指南》：成年人每日饮水约 1500–1700 ml，" +
                    "提倡少量多次、每次约 200 ml。天热、运动或出汗多时可适当增加。\n" +
                    "结石、痛风等需要多饮水的情况，可把目标调高、间隔调短；" +
                    "肾脏、心脏等需要限制饮水的疾病请遵医嘱。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(10.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressSelector(selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("提醒进度", style = MaterialTheme.typography.bodyLarge)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ProgressReminderPercentages.forEach { percent ->
                ChoiceChip(
                    selected = selected == percent,
                    onClick = { onSelect(percent) },
                    label = "$percent%",
                )
            }
        }
        Text(
            "进度落后时提醒（不含午休）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnoozeSelector(selected: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("延后提醒", style = MaterialTheme.typography.bodyLarge)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SnoozeOptions.forEach { minutes ->
                ChoiceChip(
                    selected = selected == minutes,
                    onClick = { onSelect(minutes) },
                    label = "$minutes 分钟",
                )
            }
        }
        Text(
            "通知上的「延后」只把这一次顺延，下一轮常规提醒不变",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IntervalControl(minutes: Int, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(
                onClick = { onChange(minutes - 15) },
                enabled = minutes > 15,
                modifier = Modifier.size(44.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("−", fontSize = 20.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "每 $minutes 分钟",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            OutlinedButton(
                onClick = { onChange(minutes + 15) },
                enabled = minutes < 180,
                modifier = Modifier.size(44.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("+", fontSize = 20.sp)
            }
        }
        Text(
            "15 分钟一档，最长 3 小时",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixedTimeEditor(
    times: List<Int>,
    onAdd: () -> Unit,
    onRemove: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("提醒时间", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            Text(
                "可添加任意时间",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            times.forEach { time ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    ) {
                        Text(
                            formatMinuteOfDay(time),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        IconButton(
                            onClick = { onRemove(time) },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "删除 ${formatMinuteOfDay(time)}",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            AssistChip(
                onClick = onAdd,
                label = { Text("添加时间") },
                leadingIcon = {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                },
            )
        }
        if (times.isEmpty()) {
            Text(
                "至少添加一个时间点，否则不会按固定时间提醒。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun WeekdaySelector(selected: Set<Int>, onToggle: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("适用星期", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            Text(
                if (selected.size == 7) "每天" else "已选 ${selected.size} 天",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            weekdayLabels.forEachIndexed { index, label ->
                val day = index + 1
                val active = day in selected
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable { onToggle(day) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReminderSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ReminderActionRow(
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun NotificationAmountsDialog(
    initialAmounts: List<Int>,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
    windowHeight: Dp = 720.dp,
) {
    var inputs by remember(initialAmounts) {
        mutableStateOf(initialAmounts.map(Int::toString))
    }
    val amounts = inputs.mapNotNull { it.toIntOrNull()?.takeIf { value -> value in 50..500 } }
    val valid = inputs.isNotEmpty() &&
        inputs.size <= MAX_NOTIFICATION_AMOUNT_BUTTONS &&
        amounts.size == inputs.size &&
        amounts.distinct().size == amounts.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("通知水量按钮") },
        text = {
            DialogScrollableContent(
                windowHeight = windowHeight,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "最多 3 个按钮，建议 100–300 ml。每个按钮会直接记录对应水量。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                inputs.forEachIndexed { index, value ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { input ->
                                if (input.length <= 3 && input.all(Char::isDigit)) {
                                    inputs = inputs.toMutableList().also { it[index] = input }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("按钮 ${index + 1}") },
                            suffix = { Text("ml") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        if (inputs.size > 1) {
                            IconButton(
                                onClick = {
                                    inputs = inputs.filterIndexed { i, _ -> i != index }
                                },
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "删除按钮")
                            }
                        }
                    }
                }
                if (inputs.size < MAX_NOTIFICATION_AMOUNT_BUTTONS) {
                    TextButton(
                        onClick = {
                            val next = (DefaultNotificationAmounts + listOf(150, 250, 350))
                                .map(Int::toString)
                                .firstOrNull { it !in inputs }
                                ?: "250"
                            inputs = inputs + next
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("添加按钮")
                    }
                }
                Text(
                    if (valid) "可设置 50–500 ml，按钮不能重复。" else "请输入 50–500 ml，且按钮不能重复。",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (valid) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onConfirm(amounts) },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun PermissionCheckSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestExactPermission: () -> Unit,
) {
    val systemSettingsAvailable = reminderPermissionSettingsSupported()
    var refreshTick by rememberSaveable { mutableStateOf(0) }
    val check by produceState<ReminderPermissionCheck?>(
        initialValue = null,
        key1 = refreshTick,
    ) {
        value = checkReminderPermissions()
    }
    val current = check
    val issueCount = when (current) {
        null -> null
        else -> listOfNotNull(
            current.notificationsAllowed,
            current.exactAlarmAllowed,
            current.batteryOptimizationIgnored,
        ).count { !it } +
            current.channels.count { it.importanceLabel == "已关闭" || it.soundEnabled == false }
    }
    val summary = when {
        issueCount == null -> "检查中…"
        issueCount == 0 -> "全部正常"
        else -> "$issueCount 项待处理"
    }

    CollapsibleReminderSection(
        title = "权限检查",
        summary = summary,
        summaryIsError = issueCount != null && issueCount > 0,
        expanded = expanded,
        onToggle = onToggle,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = { refreshTick++ },
                    label = { Text("重新检查") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
            if (current == null) {
                Text(
                    "检查中…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                PermissionStatusRow(
                    label = "通知权限",
                    subtitle = "允许应用发送喝水提醒通知",
                    ok = current.notificationsAllowed,
                    okText = "已开启",
                    badText = "未开启",
                    actionText = "去设置",
                    onAction = onOpenNotificationSettings,
                )
                PermissionStatusRow(
                    label = "精确闹钟权限",
                    subtitle = "Android 12 及以上需要，保证准点触发",
                    ok = current.exactAlarmAllowed,
                    okText = "已允许",
                    badText = "未允许",
                    actionText = "去授权",
                    onAction = onRequestExactPermission,
                )
                PermissionStatusRow(
                    label = "电池优化",
                    subtitle = "关闭优化可避免后台提醒被系统延迟",
                    ok = current.batteryOptimizationIgnored,
                    okText = "已忽略",
                    badText = "已优化",
                    actionText = "去设置",
                    onAction = ::openBatteryOptimizationSettings,
                )
                PermissionStatusRow(
                    label = "振动器",
                    subtitle = "设备是否支持振动",
                    ok = current.vibratorAvailable,
                    okText = "可用",
                    badText = "不可用",
                    actionText = null,
                    onAction = null,
                )
                // 国产 ROM 会把后台闹钟一并清掉，只能由用户手动加入白名单
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自启动 / 后台运行", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (systemSettingsAvailable) {
                                "国产手机需手动允许，否则锁屏后提醒可能被拦截"
                            } else {
                                "桌面端无需设置，提醒由托盘和弹窗接管"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { openAutoStartSettings() },
                        enabled = systemSettingsAvailable,
                    ) {
                        Text("去设置")
                    }
                }
                current.channels.forEach { channel ->
                    ChannelStatusRow(channel)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(
                    onClick = onOpenNotificationSettings,
                    enabled = systemSettingsAvailable,
                ) {
                    Text("打开系统通知设置")
                }
                Text(
                    "铃声、振动由系统通知渠道管理；无声时请检查系统设置里的声音与振动开关。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    subtitle: String,
    ok: Boolean?,
    okText: String,
    badText: String,
    actionText: String?,
    onAction: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = when (ok) {
                true -> Icons.Rounded.CheckCircle
                false -> Icons.Rounded.Error
                null -> Icons.Rounded.HelpOutline
            },
            contentDescription = null,
            tint = when (ok) {
                true -> MaterialTheme.colorScheme.secondary
                false -> MaterialTheme.colorScheme.error
                null -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            when (ok) {
                true -> okText
                false -> badText
                null -> "不适用"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok == false) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        if (ok == false && actionText != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionText)
            }
        }
    }
}

@Composable
private fun ChannelStatusRow(channel: ReminderChannelCheck) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.NotificationsActive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("通知渠道 · ${channel.label}", style = MaterialTheme.typography.bodyLarge)
            Text(
                "${channel.importanceLabel} · 声音${boolLabel(channel.soundEnabled)} · 振动${boolLabel(channel.vibrationEnabled)}",
                style = MaterialTheme.typography.labelMedium,
                color = if (channel.importanceLabel == "已关闭" || channel.soundEnabled == false) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

private fun boolLabel(value: Boolean?): String = when (value) {
    true -> "开启"
    false -> "关闭"
    null -> "未知"
}

@Composable
private fun ReminderPreview(amounts: List<Int>) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("该喝一点水了", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "今天已喝 1,250 ml，距离目标还差 750 ml",
                modifier = Modifier.padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                amounts.joinToString("　") { "$it ml" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun resetAfterDrinkHint(minutes: Int): String =
    "从最近一次记录起重新计算，避免刚喝完就提醒"

private fun quietAfterDrinkHint(enabled: Boolean): String =
    if (enabled) "饮水后 20 分钟内不重复提醒" else "饮水后仍按原计划提醒"

private fun formatMinuteOfDay(minutes: Int): String {
    val normalized = ((minutes % (24 * 60)) + 24 * 60) % (24 * 60)
    return "${(normalized / 60).toString().padStart(2, '0')}:${(normalized % 60).toString().padStart(2, '0')}"
}

private fun formatNextReminder(epochMillis: Long): String {
    val zone = TimeZone.currentSystemDefault()
    val trigger = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone)
    val today = Clock.System.now().toLocalDateTime(zone).date
    val clock = "${
        trigger.hour.toString().padStart(2, '0')
    }:${trigger.minute.toString().padStart(2, '0')}"
    return when (trigger.date.toEpochDays() - today.toEpochDays()) {
        0 -> clock
        1 -> "明天 $clock"
        2 -> "后天 $clock"
        else -> "${trigger.monthNumber}月${trigger.dayOfMonth}日 $clock"
    }
}

private fun nextSuggestedTime(
    now: kotlinx.datetime.LocalDateTime,
    existing: List<Int>,
): Int {
    val base = (now.hour * 60 + now.minute + 30) / 15 * 15
    var candidate = base
    while (candidate in existing) candidate += 30
    return candidate
}
