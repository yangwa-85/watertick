package io.github.yangwa85.watertick

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EmojiFoodBeverage
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.data.DEFAULT_DAILY_GOAL_ML
import io.github.yangwa85.watertick.data.DrinkConfig
import io.github.yangwa85.watertick.data.RecordPreferences
import io.github.yangwa85.watertick.data.toDrinkRecord
import io.github.yangwa85.watertick.reminder.ReminderAlarmScheduler
import io.github.yangwa85.watertick.reminder.ReminderPlanner
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.sync.SyncController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    initialDestination: Destination = Destination.TODAY,
    openRecordRequest: Int = 0,
    reminderRequest: Int = 0,
    reminderMessage: String = "",
    reminderOverlayVisible: Boolean = false,
    onPreviewReminder: () -> Unit = {},
) {
    val initialTheme = remember { AppTheme.fromId(ThemePreferences.readThemeId()) }
    val initialAccentHex = remember { ThemePreferences.readAccentHex() }
    val initialDarkMode = remember { AppDarkMode.fromId(ThemePreferences.readDarkMode()) }
    var appTheme by rememberSaveable { mutableStateOf(initialTheme) }
    var accentHex by rememberSaveable { mutableStateOf(initialAccentHex) }
    var darkMode by rememberSaveable { mutableStateOf(initialDarkMode) }
    var homeStyle by rememberSaveable {
        mutableStateOf(HomeStyle.fromId(ThemePreferences.readHomeStyleId()))
    }
    // 配饰存成一串 id，方便随界面状态保存和恢复
    var accessoryIds by rememberSaveable {
        mutableStateOf(ThemePreferences.readAccessoryIds()?.joinToString(","))
    }
    // 首页「今日节奏」图开关：属于本机布局偏好，不参与云同步
    var showPacingChart by rememberSaveable {
        mutableStateOf(ThemePreferences.readShowPacingChart())
    }
    val accessories = VesselAccessory.fromIds(accessoryIds?.split(',')?.toSet())
    val accentColor = remember(accentHex) { accentHex?.let(::parseHexColor) }

    HeShuiTheme(theme = appTheme, accentColor = accentColor, darkMode = darkMode) {
        var destination by rememberSaveable { mutableStateOf(initialDestination) }
        var showAddRecord by rememberSaveable { mutableStateOf(false) }
        var editingRecord by remember { mutableStateOf<DrinkRecord?>(null) }
        var handledRecordRequest by rememberSaveable { mutableStateOf(0) }
        var showReminderRecord by rememberSaveable { mutableStateOf(false) }
        var handledReminderRequest by rememberSaveable { mutableStateOf(0) }
        val repository = remember { AppContainer.repository }
        val entries by repository.entries.collectAsState(initial = emptyList())
        val dailyGoal by repository.dailyGoal.collectAsState(initial = DEFAULT_DAILY_GOAL_ML)
        val reminderSettings by repository.reminderSettings.collectAsState(
            initial = ReminderSettings(),
        )
        val recordPreferences by repository.recordPreferences.collectAsState(
            initial = RecordPreferences(),
        )
        // 提醒弹窗的饮品选项：稳定引用，避免每次重组都重置选中项
        val reminderDrinkOptions = remember(recordPreferences.drinks) {
            recordPreferences.drinks
                .filter { !it.hidden }
                .map { it.name }
                .ifEmpty { listOf("白水") }
        }
        // 跨零点后要跟着换到新的一天：records 的 dayOffset 依赖「今天」，不能只按 entries 缓存
        val today = rememberToday()
        val records = remember(entries, today) { entries.map { it.toDrinkRecord(today) } }
        val todayTotalMl = remember(records) {
            records.filter { it.dayOffset == 0 }.sumOf { it.amountMl }
        }

        // 开了自动备份时，数据变化后延迟写入用户选定的文件，重装后可恢复
        LaunchedEffect(entries, dailyGoal, reminderSettings, recordPreferences) {
            if (!hasAutoBackupTarget()) return@LaunchedEffect
            delay(1500)
            val json = runCatching { repository.createBackupJson() }.getOrNull() ?: return@LaunchedEffect
            writeAutoBackupIfEnabled(json)
        }
        val scheduledReminderAt = remember(reminderSettings, entries, dailyGoal, today) {
            ReminderPlanner.nextTrigger(
                settings = reminderSettings,
                now = Clock.System.now(),
                entries = entries,
                dailyGoalMl = dailyGoal,
            )
        }
        val currentTimeMillis by produceState(
            initialValue = Clock.System.now().toEpochMilliseconds(),
            key1 = destination,
        ) {
            if (destination != Destination.REMINDER) return@produceState
            while (true) {
                delay(30_000)
                value = Clock.System.now().toEpochMilliseconds()
            }
        }
        val displayedReminderAt = remember(
            scheduledReminderAt,
            currentTimeMillis,
            reminderSettings,
            entries,
            dailyGoal,
        ) {
            val scheduled = scheduledReminderAt
            if (scheduled != null && scheduled > currentTimeMillis) {
                scheduled
            } else {
                ReminderPlanner.nextTrigger(
                    settings = reminderSettings,
                    now = Instant.fromEpochMilliseconds(currentTimeMillis),
                    entries = entries,
                    dailyGoalMl = dailyGoal,
                )
            }
        }
        val snackbarHostState = remember { SnackbarHostState() }
        val recordSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val syncController = remember { SyncController(repository, scope) }
        val syncState by syncController.status.collectAsState()

        LaunchedEffect(Unit) { syncController.syncOnStart() }
        LaunchedEffect(Unit) {
            repository.localChanges.collect { syncController.onLocalChange() }
        }

        // 设置冲突提示：只弹一次，之后的提示在云同步设置页常驻展示
        val shownConflictNotice = rememberSaveable { mutableStateOf(syncState.conflictNotice) }
        LaunchedEffect(syncState.conflictNotice) {
            val notice = syncState.conflictNotice
            if (!notice.isNullOrBlank() && notice != shownConflictNotice.value) {
                shownConflictNotice.value = notice
                snackbarHostState.showSnackbar(notice, duration = SnackbarDuration.Long)
            }
        }

        LaunchedEffect(scheduledReminderAt) {
            ReminderAlarmScheduler.scheduleNext(scheduledReminderAt)
        }

        LaunchedEffect(openRecordRequest) {
            if (openRecordRequest > handledRecordRequest) {
                handledRecordRequest = openRecordRequest
                destination = Destination.TODAY
                editingRecord = null
                showAddRecord = true
            }
        }

        // 桌面端到点提醒：直接弹录入页（系统通知不再承担记录入口）
        LaunchedEffect(reminderRequest) {
            if (reminderRequest > handledReminderRequest) {
                handledReminderRequest = reminderRequest
                showReminderRecord = true
            }
        }

        fun openRecordEditor(record: DrinkRecord? = null) {
            editingRecord = record
            showAddRecord = true
        }

        var pendingRecordDraft by remember { mutableStateOf<RecordDraft?>(null) }

        fun commitRecord(draft: RecordDraft, markedBackfill: Boolean) {
            val recordToEdit = editingRecord
            showAddRecord = false
            editingRecord = null
            scope.launch {
                try {
                    // 先记住这次选择，避免等撤销提示消失后再写一次偏好、触发第二次同步
                    repository.rememberRecordChoice(draft.drink, draft.amountMl)
                    if (recordToEdit != null) {
                        val updated = repository.updateEntry(
                            id = recordToEdit.id,
                            amountMl = draft.amountMl,
                            drinkType = draft.drink,
                            occurredAt = draft.occurredAt,
                        )
                        if (!updated) {
                            snackbarHostState.showSnackbar("记录已不存在，无法修改")
                            return@launch
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = "已更新记录",
                            actionLabel = "撤销",
                            withDismissAction = true,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            repository.updateEntry(
                                id = recordToEdit.id,
                                amountMl = recordToEdit.amountMl,
                                drinkType = recordToEdit.drink,
                                occurredAt = recordToEdit.occurredAt,
                            )
                        }
                    } else {
                        val saved = repository.addEntry(
                            amountMl = draft.amountMl,
                            drinkType = draft.drink,
                            occurredAt = draft.occurredAt,
                            source = if (markedBackfill) "补记" else "本机",
                        )
                        // 已经喝了，取消可能还挂着的「延后提醒」
                        ReminderAlarmScheduler.cancelSnooze()
                        val result = snackbarHostState.showSnackbar(
                            message = "已记录 ${draft.amountMl} ml · ${draft.timeLabel}",
                            actionLabel = "撤销",
                            withDismissAction = true,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            repository.undoEntry(saved.id)
                        }
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    snackbarHostState.showSnackbar("记录保存失败，请重试")
                }
            }
        }

        fun addRecord(draft: RecordDraft) {
            // 编辑旧记录不询问；新增时，大水量或时间明显偏早都先确认一次
            if (editingRecord == null) {
                val elapsed = Clock.System.now().toEpochMilliseconds() - draft.occurredAt
                if (draft.amountMl >= 500 || elapsed > 30 * 60_000L) {
                    pendingRecordDraft = draft
                    return
                }
            }
            commitRecord(draft, markedBackfill = false)
        }

        fun deleteRecord(record: DrinkRecord) {
            showAddRecord = false
            editingRecord = null
            scope.launch {
                try {
                    repository.undoEntry(record.id)
                    val result = snackbarHostState.showSnackbar(
                        message = "已删除 ${record.amountMl} ml 记录",
                        actionLabel = "撤销",
                        withDismissAction = true,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        repository.restoreEntry(record.id)
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    snackbarHostState.showSnackbar("删除失败，请重试")
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    val canQuickAdd = event.type == KeyEventType.KeyDown &&
                        event.isCtrlPressed &&
                        event.key == Key.Enter &&
                        destination == Destination.TODAY &&
                        !showAddRecord &&
                        editingRecord == null &&
                        pendingRecordDraft == null
                    if (canQuickAdd) {
                        openRecordEditor()
                        true
                    } else {
                        false
                    }
                },
        ) {
            val wide = maxWidth >= 800.dp
            // 存成局部变量：后面在嵌套 lambda（弹窗内容）里不能直接用 BoxWithConstraintsScope.maxHeight
            val windowMaxHeight = maxHeight
            WaterBackdrop()

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                // 沉浸式：不再由外框统一给系统栏让位，各页面自己决定哪里让位
                contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!wide) {
                        MobileNavigation(
                            selected = destination,
                            onSelect = { destination = it },
                            onAdd = { openRecordEditor() },
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (wide) {
                        DesktopNavigation(
                            selected = destination,
                            onSelect = { destination = it },
                            onAdd = { openRecordEditor() },
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        // 页面之间用极短的淡入 + 轻微横移切换，避免办公场景里的突兀跳转
                        AnimatedContent(
                            targetState = destination,
                            transitionSpec = {
                                val forward = targetState.ordinal >= initialState.ordinal
                                val enter = fadeIn(tween(240, delayMillis = 60)) +
                                    slideInHorizontally(
                                        animationSpec = tween(320, easing = FastOutSlowInEasing),
                                    ) { fullWidth -> if (forward) fullWidth / 18 else -fullWidth / 18 }
                                val exit = fadeOut(tween(140)) +
                                    slideOutHorizontally(
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    ) { fullWidth -> if (forward) -fullWidth / 26 else fullWidth / 26 }
                                (enter togetherWith exit).using(SizeTransform(clip = false))
                            },
                            label = "page-transition",
                        ) { page ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                when (page) {
                                    Destination.TODAY -> TodayScreen(
                                        records = records,
                                        goal = dailyGoal,
                                        wide = wide,
                                        homeStyle = homeStyle,
                                        accessories = accessories,
                                        showPacingChart = showPacingChart,
                                        reminderSettings = reminderSettings,
                                        nextReminderAtEpochMillis = displayedReminderAt,
                                        syncState = syncState,
                                        onOpenReminder = { destination = Destination.REMINDER },
                                        onSyncNow = { scope.launch { syncController.syncNow() } },
                                        onAddRecord = { openRecordEditor() },
                                        onEditRecord = { openRecordEditor(it) },
                                    )
                                    Destination.HISTORY -> HistoryScreen(
                                        records = records,
                                        goal = dailyGoal,
                                        onEditRecord = { openRecordEditor(it) },
                                    )
                                    Destination.REMINDER -> ReminderScreen(
                                        initialSettings = reminderSettings,
                                        nextReminderAtEpochMillis = displayedReminderAt,
                                        dailyGoalMl = dailyGoal,
                                        onSettingsChanged = { updated ->
                                            scope.launch { repository.saveReminderSettings(updated) }
                                        },
                                        windowHeight = windowMaxHeight,
                                    )
                                    Destination.SETTINGS -> SettingsScreen(
                                        selectedTheme = appTheme,
                                        selectedAccentHex = accentHex,
                                        darkMode = darkMode,
                                        selectedHomeStyle = homeStyle,
                                        selectedAccessories = accessories,
                                        showPacingChart = showPacingChart,
                                        dailyGoalMl = dailyGoal,
                                        recordPreferences = recordPreferences,
                                        reminderSettings = reminderSettings,
                                        todayTotalMl = todayTotalMl,
                                        syncController = syncController,
                                        previewActive = reminderOverlayVisible,
                                        onPreviewReminder = onPreviewReminder,
                                        onRecordPreferencesChanged = { preferences ->
                                            scope.launch { repository.saveRecordPreferences(preferences) }
                                        },
                                        onCreateBackup = { repository.createBackupJson() },
                                        onImportBackup = { raw -> repository.importBackupJson(raw) },
                                        onDarkModeSelected = { selected ->
                                            darkMode = selected
                                            ThemePreferences.writeDarkMode(selected.id)
                                        },
                                        onThemeSelected = { selected ->
                                            appTheme = selected
                                            accentHex = null
                                            ThemePreferences.writeThemeId(selected.id)
                                            ThemePreferences.writeAccentHex(null)
                                        },
                                        onHomeStyleSelected = { selected ->
                                            homeStyle = selected
                                            ThemePreferences.writeHomeStyleId(selected.id)
                                        },
                                        onAccessoriesSelected = { selected ->
                                            accessoryIds = selected.joinToString(",") { it.id }
                                            ThemePreferences.writeAccessoryIds(selected.map { it.id }.toSet())
                                        },
                                        onShowPacingChartChanged = { show ->
                                            showPacingChart = show
                                            ThemePreferences.writeShowPacingChart(show)
                                        },
                                        onAccentSelected = { color ->
                                            val hex = color?.toHexString()
                                            accentHex = hex
                                            ThemePreferences.writeAccentHex(hex)
                                        },
                                        onDailyGoalSelected = { newGoal ->
                                            scope.launch { repository.setDailyGoal(newGoal) }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showAddRecord) {
                if (wide) {
                    AlertDialog(
                        onDismissRequest = {
                            showAddRecord = false
                            editingRecord = null
                        },
                        confirmButton = {},
                        title = {
                            Text(
                                if (editingRecord != null) "编辑记录" else "记录喝水",
                                style = MaterialTheme.typography.headlineMedium,
                            )
                        },
                        text = {
                            // 桌面窗口不够高时，AlertDialog 会裁掉底部内容；
                            // 限高并允许滚动，保证「记录 xxx ml」始终能滚到。
                            DialogScrollableContent(windowHeight = windowMaxHeight) {
                                AddRecordContent(
                                    preferences = recordPreferences,
                                    initialRecord = editingRecord,
                                    onSave = ::addRecord,
                                    onDelete = editingRecord?.let { record ->
                                        { deleteRecord(record) }
                                    },
                                    windowHeight = windowMaxHeight,
                                )
                            }
                        },
                    )
                } else {
                    ModalBottomSheet(
                        onDismissRequest = {
                            showAddRecord = false
                            editingRecord = null
                        },
                        sheetState = recordSheetState,
                        containerColor = MaterialTheme.colorScheme.surface,
                        dragHandle = {
                            Box(
                                modifier = Modifier
                                    .padding(top = 10.dp, bottom = 2.dp)
                                    .size(width = 42.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    ),
                            )
                        },
                    ) {
                        RecordSheetLayout(
                            title = if (editingRecord != null) "编辑记录" else "记录喝水",
                            onDismiss = {
                                showAddRecord = false
                                editingRecord = null
                            },
                        ) {
                            AddRecordContent(
                                preferences = recordPreferences,
                                initialRecord = editingRecord,
                                onSave = ::addRecord,
                                onDelete = editingRecord?.let { record ->
                                    { deleteRecord(record) }
                                },
                                windowHeight = windowMaxHeight,
                            )
                        }
                    }
                }
            }

            pendingRecordDraft?.let { draft ->
                val isLarge = draft.amountMl >= 500
                AlertDialog(
                    onDismissRequest = { pendingRecordDraft = null },
                    title = {
                        Text(if (isLarge) "这次喝水怎么记？" else "这条是补记吗？")
                    },
                    text = {
                        Text(
                            if (isLarge) {
                                "记录 ${draft.amountMl} ml。一次喝完和分几次补记，节奏分析的判断不一样。"
                            } else {
                                "记录时间早于现在。如果是补记之前喝的，节奏分析会跳过这一条，避免误判。"
                            },
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                pendingRecordDraft = null
                                commitRecord(draft, markedBackfill = false)
                            },
                        ) {
                            Text("一次喝完")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                pendingRecordDraft = null
                                commitRecord(draft, markedBackfill = true)
                            },
                        ) {
                            Text("分几次补记")
                        }
                    },
                )
            }

            if (showReminderRecord) {
                ReminderRecordDialog(
                    message = reminderMessage,
                    quickAmounts = recordPreferences.quickAmounts,
                    drinkOptions = reminderDrinkOptions,
                    initialDrink = recordPreferences.lastDrinkName ?: "",
                    snoozeMinutes = reminderSettings.snoozeMinutes,
                    onRecord = { amountMl, drink ->
                        showReminderRecord = false
                        addRecord(
                            RecordDraft(
                                amountMl = amountMl,
                                drink = drink,
                                occurredAt = Clock.System.now().toEpochMilliseconds(),
                                timeLabel = "现在",
                            ),
                        )
                    },
                    onSnooze = {
                        showReminderRecord = false
                        // 只顺延这一轮，不改变下一轮的常规计划
                        ReminderAlarmScheduler.scheduleSnooze(
                            Clock.System.now().toEpochMilliseconds() +
                                reminderSettings.snoozeMinutes * 60_000L,
                        )
                    },
                    onSkip = { showReminderRecord = false },
                )
            }
        }
    }
}

@Composable
private fun MobileNavigation(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    onAdd: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(bottom = 2.dp),
        shape = RoundedCornerShape(AppDimens.heroRadius),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Destination.entries.forEachIndexed { index, item ->
                if (index == 2) {
                    // 中央记录键：一圈很淡的光晕 + 主色渐变，按下去有回弹
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .pressClick(pressedScale = 0.9f, onClick = onAdd),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.secondary,
                                        ),
                                    ),
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = "记录喝水",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
                val active = selected == item
                val activeBackground by animateColorAsState(
                    targetValue = if (active) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(AppMotion.quick),
                    label = "nav-background",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (active) 1.05f else 0.92f,
                    animationSpec = spring(
                        dampingRatio = 0.52f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "nav-icon-scale",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(activeBackground)
                        .clickable { onSelect(item) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopNavigation(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    onAdd: () -> Unit,
) {
    Surface(
        modifier = Modifier.width(216.dp).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary,
                                ),
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column {
                    Text("喝水", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "安静地记录",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp).height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("记录喝水")
            }

            Destination.entries.forEach { item ->
                val isSelected = selected == item
                val rowColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(AppMotion.quick),
                    label = "desktop-nav-color",
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .pressClick(pressedScale = 0.98f) { onSelect(item) },
                    shape = RoundedCornerShape(14.dp),
                    color = rowColor,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = item.label,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                "本地优先 · 无广告",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/** 新记录默认水量：从 100 ml 起步，再用 ± 按 50 ml 调整 */
private const val DEFAULT_RECORD_AMOUNT_ML = 100

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRecordContent(
    preferences: RecordPreferences,
    initialRecord: DrinkRecord? = null,
    onSave: (RecordDraft) -> Unit,
    onDelete: (() -> Unit)? = null,
    windowHeight: Dp = 720.dp,
) {
    val now = remember { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val initialDateTime = remember(initialRecord?.id) {
        initialRecord?.let {
            Instant.fromEpochMilliseconds(it.occurredAt)
                .toLocalDateTime(TimeZone.currentSystemDefault())
        }
    }
    val availableDrinks = remember(preferences.drinks, initialRecord?.drink) {
        val visible = preferences.drinks.filter { drink ->
            !drink.hidden || drink.name == initialRecord?.drink
        }.ifEmpty {
            preferences.drinks.take(1)
        }
        val legacyDrink = initialRecord?.drink
        if (legacyDrink != null && visible.none { it.name == legacyDrink }) {
            visible + DrinkConfig(
                id = "legacy_$legacyDrink",
                name = legacyDrink,
                iconKey = "other",
                defaultAmountMl = initialRecord.amountMl,
                hidden = true,
                builtIn = false,
            )
        } else {
            visible
        }
    }
    val preferredDrink = initialRecord?.drink
        ?: preferences.lastDrinkName?.takeIf { name -> availableDrinks.any { it.name == name } }
        ?: availableDrinks.firstOrNull()?.name
        ?: "白水"
    var amount by rememberSaveable(initialRecord?.id) {
        mutableIntStateOf(initialRecord?.amountMl ?: DEFAULT_RECORD_AMOUNT_ML)
    }
    var drink by rememberSaveable(initialRecord?.id) {
        mutableStateOf(preferredDrink)
    }
    var selectedEpochDay by rememberSaveable(initialRecord?.id) {
        mutableIntStateOf(initialDateTime?.date?.toEpochDays() ?: now.date.toEpochDays())
    }
    var hour by rememberSaveable(initialRecord?.id) {
        mutableIntStateOf(initialDateTime?.hour ?: now.hour)
    }
    var minute by rememberSaveable(initialRecord?.id) {
        mutableIntStateOf(initialDateTime?.minute ?: now.minute)
    }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    val timeLabel = recordTimeLabel(now, selectedEpochDay, hour, minute)
    val drinks = availableDrinks.map { option ->
        DrinkOption(option.name, drinkIcon(option.iconKey))
    }
    val quickAmounts = preferences.quickAmounts.ifEmpty { listOf(200, 250, 350) }

    Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        RecordHint(
            icon = drinks.firstOrNull { it.label == drink }?.icon ?: Icons.Rounded.WaterDrop,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            drinks.forEach { option ->
                val selected = drink == option.label
                Surface(
                    modifier = Modifier
                        .width(76.dp)
                        .clickable { drink = option.label },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            option.icon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            option.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            quickAmounts.forEach { preset ->
                ChoiceChip(
                    selected = amount == preset,
                    onClick = { amount = preset },
                    label = "$preset ml",
                )
            }
        }

        // 容量是这一页的主角：中间大数字，两侧圆形步进，数值变化时滚动过渡
        val shownAmount by animateIntAsState(
            targetValue = amount,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "sheet-amount",
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepButton(
                label = "−",
                enabled = amount > 50,
                onClick = { amount = (amount - 50).coerceAtLeast(50) },
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = shownAmount.toString(),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "ml",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                }
                Text(
                    text = "每次调整 50 ml",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
            }
            StepButton(
                label = "+",
                enabled = amount < 2000,
                onClick = { amount = (amount + 50).coerceAtMost(2000) },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "记录时间",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showTimePicker = true }) {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(timeLabel)
            }
        }

        Button(
            onClick = {
                val selectedDate = LocalDate.fromEpochDays(selectedEpochDay)
                val occurredAt = LocalDateTime(
                    date = selectedDate,
                    time = LocalTime(hour = hour, minute = minute),
                ).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
                onSave(
                    RecordDraft(
                        amountMl = amount,
                        drink = drink,
                        occurredAt = occurredAt,
                        timeLabel = timeLabel,
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                when {
                    initialRecord != null -> "保存修改"
                    timeLabel == "现在" -> "记录 $amount ml"
                    else -> "补录 $amount ml"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (initialRecord != null && onDelete != null) {
            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text("删除这条记录")
            }
        }
    }

    if (showTimePicker) {
        RecordTimeDialog(
            now = now,
            initialEpochDay = selectedEpochDay,
            initialHour = hour,
            initialMinute = minute,
            onDismiss = { showTimePicker = false },
            onConfirm = { selectedDay, selectedHour, selectedMinute ->
                selectedEpochDay = selectedDay
                hour = selectedHour
                minute = selectedMinute
                showTimePicker = false
            },
            windowHeight = windowHeight,
        )
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除记录") },
            text = { Text("这条饮水记录会从今天和统计中移除，删除后仍可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}

private fun recordTimeLabel(
    now: kotlinx.datetime.LocalDateTime,
    selectedEpochDay: Int,
    hour: Int,
    minute: Int,
): String {
    val todayEpochDay = now.date.toEpochDays()
    val dayOffset = todayEpochDay - selectedEpochDay
    val selectedDate = LocalDate.fromEpochDays(selectedEpochDay)
    val clock = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    return when {
        dayOffset == 0 && hour == now.hour && minute == now.minute -> "现在"
        dayOffset == 0 -> "今天 $clock"
        dayOffset == 1 -> "昨天 $clock"
        dayOffset == 2 -> "前天 $clock"
        else -> "${selectedDate.monthNumber}月${selectedDate.dayOfMonth}日 $clock"
    }
}

/** 圆形步进按钮：按下有回弹，到达上下限时变灰。记录浮层与提醒弹窗共用 */
@Composable
fun StepButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .size(48.dp)
            .pressClick(enabled = enabled, pressedScale = 0.9f, onClick = onClick),
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 0.16f else 0.05f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                },
            )
        }
    }
}

private data class DrinkOption(val label: String, val icon: ImageVector)

fun drinkIcon(iconKey: String): ImageVector = when (iconKey) {
    "coffee" -> Icons.Rounded.LocalCafe
    "tea" -> Icons.Rounded.EmojiFoodBeverage
    "milk" -> Icons.Rounded.LocalDrink
    "other" -> Icons.Rounded.MoreHoriz
    else -> Icons.Rounded.WaterDrop
}
