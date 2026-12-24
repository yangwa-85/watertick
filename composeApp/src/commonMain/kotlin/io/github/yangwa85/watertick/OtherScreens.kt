package io.github.yangwa85.watertick

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.data.CLIPBOARD_BACKUP_MAX_CHARS
import io.github.yangwa85.watertick.data.RecordPreferences
import io.github.yangwa85.watertick.reminder.ReminderSettings
import io.github.yangwa85.watertick.sync.SyncController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(
    records: List<DrinkRecord>,
    goal: Int,
    onEditRecord: (DrinkRecord) -> Unit,
) {
    RealHistoryScreen(
        records = records,
        goal = goal,
        onEditRecord = onEditRecord,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    selectedTheme: AppTheme,
    selectedAccentHex: String?,
    darkMode: AppDarkMode,
    selectedHomeStyle: HomeStyle,
    selectedAccessories: Set<VesselAccessory>,
    showPacingChart: Boolean,
    dailyGoalMl: Int,
    recordPreferences: RecordPreferences,
    reminderSettings: ReminderSettings,
    todayTotalMl: Int,
    syncController: SyncController,
    previewActive: Boolean = false,
    onPreviewReminder: () -> Unit = {},
    onThemeSelected: (AppTheme) -> Unit,
    onAccentSelected: (Color?) -> Unit,
    onDarkModeSelected: (AppDarkMode) -> Unit,
    onHomeStyleSelected: (HomeStyle) -> Unit,
    onAccessoriesSelected: (Set<VesselAccessory>) -> Unit,
    onShowPacingChartChanged: (Boolean) -> Unit,
    onDailyGoalSelected: (Int) -> Unit,
    onRecordPreferencesChanged: (RecordPreferences) -> Unit,
    onCreateBackup: suspend () -> String,
    onImportBackup: suspend (String) -> Result<Unit>,
) {
    val selectedAccent = remember(selectedAccentHex) { selectedAccentHex?.let(::parseHexColor) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showCustomColorDialog by rememberSaveable { mutableStateOf(false) }
    var showAccentDialog by rememberSaveable { mutableStateOf(false) }
    val accentLabel = selectedAccentHex?.let { hex ->
        AppAccentColors.firstOrNull { option ->
            option.color?.toHexString()?.equals(hex, ignoreCase = true) == true
        }?.label ?: hex
    } ?: "默认"
    var customHexInput by rememberSaveable { mutableStateOf(selectedAccentHex ?: "#0B7FA8") }
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var showDarkModeDialog by rememberSaveable { mutableStateOf(false) }
    var showHomeStyleDialog by rememberSaveable { mutableStateOf(false) }
    var showAccessoriesDialog by rememberSaveable { mutableStateOf(false) }
    var showImportBackupDialog by rememberSaveable { mutableStateOf(false) }
    var showRecordPreferences by rememberSaveable { mutableStateOf(false) }
    var showWidgetGallery by rememberSaveable { mutableStateOf(false) }
    var showSyncSettings by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showAppearanceSettings by rememberSaveable { mutableStateOf(false) }
    var showBackupSettings by rememberSaveable { mutableStateOf(false) }
    var showAboutSettings by rememberSaveable { mutableStateOf(false) }
    // 开机启动：jpackage 启动器下可见（便携版同样可用），Android 上 supported=false
    val autoStartSupported = remember { AutoStart.isSupported() }
    var autoStartEnabled by remember { mutableStateOf(AutoStart.isEnabled()) }
    var autoStartMessage by remember { mutableStateOf<String?>(null) }
    var autoStartIsError by remember { mutableStateOf(false) }
    // 预览提醒：全屏窗口打开期间入口禁用并显示倒数，避免重复点击叠出多个窗口
    var previewCountdown by remember { mutableIntStateOf(0) }
    LaunchedEffect(previewActive) {
        if (!previewActive) {
            previewCountdown = 0
            return@LaunchedEffect
        }
        previewCountdown = 30
        while (previewCountdown > 0) {
            delay(1000)
            previewCountdown--
        }
    }
    val syncState by syncController.status.collectAsState()
    var importBackupText by rememberSaveable { mutableStateOf("") }
    var backupMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var backupMessageIsError by rememberSaveable { mutableStateOf(false) }

    fun reportBackup(message: String, isError: Boolean = false) {
        backupMessage = message
        backupMessageIsError = isError
    }

    val backupFiles = rememberBackupFileActions(
        onMessage = { message, isError -> reportBackup(message, isError) },
        onImportContent = { content ->
            importBackupText = content
            showImportBackupDialog = true
        },
        onAutoBackupChanged = { },
    )
    var goalInput by rememberSaveable(dailyGoalMl) { mutableStateOf(dailyGoalMl.toString()) }
    val parsedGoal = goalInput.toIntOrNull()
    val goalIsValid = parsedGoal != null && parsedGoal in 500..6000

    if (showRecordPreferences) {
        RecordPreferencesEditor(
            preferences = recordPreferences,
            onSave = onRecordPreferencesChanged,
            onBack = { showRecordPreferences = false },
        )
        return
    }

    if (showWidgetGallery) {
        WidgetGalleryScreen(onBack = { showWidgetGallery = false })
        return
    }

    if (showSyncSettings) {
        SyncSettingsScreen(controller = syncController, onBack = { showSyncSettings = false })
        return
    }

    if (showHelp) {
        HelpScreen(
            onBack = { showHelp = false },
            reminderSettings = reminderSettings,
            todayTotalMl = todayTotalMl,
            dailyGoalMl = dailyGoalMl,
            syncState = syncState,
        )
        return
    }

    if (showAppearanceSettings) {
        AppearanceSettingsPage(
            selectedTheme = selectedTheme,
            accentLabel = accentLabel,
            darkMode = darkMode,
            selectedHomeStyle = selectedHomeStyle,
            selectedAccessories = selectedAccessories,
            onThemeSelected = onThemeSelected,
            onOpenAccent = { showAccentDialog = true },
            onOpenHomeStyle = { showHomeStyleDialog = true },
            onOpenAccessories = { showAccessoriesDialog = true },
            onOpenDarkMode = { showDarkModeDialog = true },
            onBack = { showAppearanceSettings = false },
        )
        return
    }

    if (showBackupSettings) {
        BackupSettingsPage(
            canUseFiles = backupFiles.canUseFiles,
            autoBackupEnabled = backupFiles.autoBackupEnabled,
            autoBackupLabel = backupFiles.autoBackupLabel,
            backupMessage = backupMessage,
            backupMessageIsError = backupMessageIsError,
            onCopyBackup = {
                scope.launch {
                    val result = runCatching { onCreateBackup() }
                    result.fold(
                        onSuccess = { json ->
                            if (json.length > CLIPBOARD_BACKUP_MAX_CHARS) {
                                reportBackup(
                                    "备份数据较多，请使用「导出备份文件」",
                                    isError = true,
                                )
                            } else {
                                clipboard.setText(AnnotatedString(json))
                                reportBackup("备份已复制（未加密，仅建议少量数据），共 ${json.length} 个字符")
                            }
                        },
                        onFailure = { error ->
                            reportBackup(
                                "导出失败：${error.message ?: "未知错误"}",
                                isError = true,
                            )
                        },
                    )
                }
            },
            onImportClipboard = {
                val text = clipboard.getText()?.text
                when {
                    text.isNullOrBlank() -> reportBackup("剪贴板中没有备份文本", isError = true)
                    text.length > CLIPBOARD_BACKUP_MAX_CHARS -> reportBackup(
                        "剪贴板备份数据过多，请改用「从文件恢复」",
                        isError = true,
                    )
                    else -> {
                        importBackupText = text
                        showImportBackupDialog = true
                    }
                }
            },
            onExportFile = {
                scope.launch {
                    runCatching { onCreateBackup() }.fold(
                        onSuccess = { json -> backupFiles.exportToFile(json) },
                        onFailure = { error ->
                            reportBackup(
                                "导出失败：${error.message ?: "未知错误"}",
                                isError = true,
                            )
                        },
                    )
                }
            },
            onPickImportFile = { backupFiles.pickImportFile() },
            onToggleAutoBackup = {
                if (backupFiles.autoBackupEnabled) {
                    backupFiles.disableAutoBackup()
                } else {
                    scope.launch {
                        runCatching { onCreateBackup() }.onSuccess { json ->
                            backupFiles.enableAutoBackup(json)
                        }
                    }
                }
            },
            onBack = { showBackupSettings = false },
        )
        return
    }

    if (showAboutSettings) {
        AboutSettingsPage(onBack = { showAboutSettings = false })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { PageHeader(title = "我的", subtitle = "简单设置，没有会员和广告") }
        item {
            SettingsSection(title = "饮水") {
                SettingsRow(
                    title = "每日目标",
                    value = "$dailyGoalMl ml",
                    onClick = {
                        goalInput = dailyGoalMl.toString()
                        showGoalDialog = true
                    },
                )
                SettingsRow(
                    title = "饮品与常用量",
                    value = "${recordPreferences.visibleDrinks.size} 种饮品 · " +
                        "${recordPreferences.quickAmounts.size} 个常用量",
                    onClick = { showRecordPreferences = true },
                )
                SettingsRow(
                    title = "今日节奏图",
                    value = if (showPacingChart) "已显示" else "已隐藏",
                    onClick = { onShowPacingChartChanged(!showPacingChart) },
                )
            }
        }
        item {
            SettingsSection(title = "主题与外观") {
                SettingsRow(
                    title = "界面风格与颜色",
                    value = "${selectedTheme.displayName} · $accentLabel · ${darkMode.label}",
                    onClick = { showAppearanceSettings = true },
                )
            }
        }
        item {
            SettingsSection(title = "提醒与桌面") {
                if (autoStartSupported) {
                    SettingsRow(
                        title = AutoStart.platformLabel(),
                        value = if (autoStartEnabled) "已开启" else "未开启",
                        onClick = {
                            val result = AutoStart.setEnabled(!autoStartEnabled)
                            autoStartEnabled = result.enabled
                            autoStartIsError = result.error != null
                            autoStartMessage = result.error ?: if (result.enabled) {
                                "已开启：登录后在托盘运行，到点照常提醒"
                            } else {
                                "已关闭开机启动"
                            }
                        },
                    )
                    autoStartMessage?.let { message ->
                        Text(
                            message,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (autoStartIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    SettingsRow(
                        title = "提醒方式",
                        value = if (previewActive) {
                            if (previewCountdown > 0) {
                                "预览中，$previewCountdown 秒后自动关闭"
                            } else {
                                "预览中"
                            }
                        } else {
                            "独立窗口置顶弹出，不用切回应用"
                        },
                        // 预览窗口打开时不可再点，避免重复弹出
                        onClick = if (previewActive) null else onPreviewReminder,
                    )
                }
                SettingsRow(
                    title = "桌面小部件",
                    value = "4 种样式",
                    onClick = { showWidgetGallery = true },
                )
            }
        }
        item {
            SettingsSection(title = "多设备与数据") {
                SettingsRow(
                    title = "云同步",
                    value = syncState.label,
                    onClick = { showSyncSettings = true },
                )
                SettingsRow(
                    title = "备份与恢复",
                    value = "文件 · 剪贴板 · 自动备份",
                    onClick = { showBackupSettings = true },
                )
            }
        }
        item {
            SettingsSection(title = "帮助与关于") {
                SettingsRow(
                    title = "使用指南与自检",
                    value = "教程 · 检查",
                    onClick = { showHelp = true },
                )
                SettingsRow(
                    title = "关于与更新",
                    value = "版本 ${appVersion()}",
                    onClick = { showAboutSettings = true },
                )
            }
        }
    }

    if (showImportBackupDialog) {
        AlertDialog(
            onDismissRequest = { showImportBackupDialog = false },
            title = { Text("恢复本机备份") },
            text = {
                Text(
                    "将读取备份内容并与当前数据合并，现有记录不会被删除。" +
                        "主题、配饰等偏好会在下次启动时生效。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = importBackupText
                        showImportBackupDialog = false
                        scope.launch {
                            val outcome = onImportBackup(text)
                            outcome.fold(
                                onSuccess = { reportBackup("备份已恢复，记录与设置已更新") },
                                onFailure = { error ->
                                    reportBackup(
                                        "恢复失败：${error.message ?: "备份格式无效"}",
                                        isError = true,
                                    )
                                },
                            )
                        }
                    },
                ) {
                    Text("导入")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportBackupDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showCustomColorDialog) {
        val preview = parseHexColor(customHexInput)
        AlertDialog(
            onDismissRequest = { showCustomColorDialog = false },
            title = { Text("自定义应用颜色") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .background(
                                preview ?: MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape,
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (preview == null) {
                            Text("?", style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                    OutlinedTextField(
                        value = customHexInput,
                        onValueChange = { customHexInput = it.uppercase() },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("十六进制颜色") },
                        placeholder = { Text("#0B7FA8") },
                        singleLine = true,
                        isError = preview == null && customHexInput.isNotBlank(),
                        supportingText = {
                            Text(
                                if (preview == null) "请输入 6 位十六进制颜色，例如 #0B7FA8"
                                else "保存后立即应用，并自动保证文字对比度",
                            )
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = preview != null,
                    onClick = {
                        preview?.let(onAccentSelected)
                        showCustomColorDialog = false
                    },
                ) {
                    Text("应用")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomColorDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showAccentDialog) {
        AlertDialog(
            onDismissRequest = { showAccentDialog = false },
            title = { Text("应用颜色") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "只改变主色，不改变界面布局",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AccentColorGrid(
                        selectedTheme = selectedTheme,
                        selectedColor = selectedAccent,
                        onSelect = { color ->
                            onAccentSelected(color)
                            showAccentDialog = false
                        },
                    )
                    TextButton(
                        onClick = {
                            showAccentDialog = false
                            customHexInput = selectedAccentHex
                                ?: selectedTheme.previewColors.first().toHexString()
                            showCustomColorDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Rounded.Palette,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("自定义十六进制颜色")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccentDialog = false }) {
                    Text("关闭")
                }
            },
        )
    }

    if (showAccessoriesDialog) {
        val isCup = selectedHomeStyle == HomeStyle.CUP
        AlertDialog(
            onDismissRequest = { showAccessoriesDialog = false },
            title = { Text("杯子配饰") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(if (isCup) 176.dp else 152.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            HomeStylePreview(
                                style = selectedHomeStyle,
                                accessories = selectedAccessories,
                                large = true,
                            )
                        }
                    }
                    Text(
                        "点选后上面的预览会跟着变。吸管和小纸伞只有玻璃杯放得下；水球和圆环不显示配饰。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        VesselAccessory.entries.forEach { accessory ->
                            val selected = accessory in selectedAccessories
                            ChoiceChip(
                                selected = selected,
                                onClick = {
                                    onAccessoriesSelected(
                                        if (selected) selectedAccessories - accessory
                                        else selectedAccessories + accessory,
                                    )
                                },
                                label = if (accessory.cupOnly) "${accessory.label}（仅玻璃杯）" else accessory.label,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccessoriesDialog = false }) {
                    Text("完成")
                }
            },
        )
    }

    if (showHomeStyleDialog) {
        AlertDialog(
            onDismissRequest = { showHomeStyleDialog = false },
            title = { Text("首页样式") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "选好后回到首页即可看到，点选即生效。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HomeStyle.entries.chunked(2).forEach { rowStyles ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowStyles.forEach { style ->
                                HomeStyleOption(
                                    style = style,
                                    selected = selectedHomeStyle == style,
                                    onClick = { onHomeStyleSelected(style) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowStyles.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHomeStyleDialog = false }) {
                    Text("完成")
                }
            },
        )
    }

    if (showDarkModeDialog) {
        AlertDialog(
            onDismissRequest = { showDarkModeDialog = false },
            title = { Text("深浅模式") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppDarkMode.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDarkModeSelected(option)
                                    showDarkModeDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = darkMode == option,
                                onClick = {
                                    onDarkModeSelected(option)
                                    showDarkModeDialog = false
                                },
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDarkModeDialog = false }) {
                    Text("关闭")
                }
            },
        )
    }

    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("每日饮水目标") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(1500, 1700, 2000, 2500, 3000, 3500, 4000).forEach { preset ->
                            ChoiceChip(
                                selected = parsedGoal == preset,
                                onClick = { goalInput = preset.toString() },
                                label = "$preset",
                            )
                        }
                    }
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { input ->
                            if (input.length <= 4 && input.all(Char::isDigit)) {
                                goalInput = input
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("目标水量") },
                        suffix = { Text("ml") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = !goalIsValid,
                        supportingText = {
                            Text("可设置 500～6000 ml")
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = goalIsValid,
                    onClick = {
                        parsedGoal?.let(onDailyGoalSelected)
                        showGoalDialog = false
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoalDialog = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun SettingsPageHeader(title: String, subtitle: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AppearanceSettingsPage(
    selectedTheme: AppTheme,
    accentLabel: String,
    darkMode: AppDarkMode,
    selectedHomeStyle: HomeStyle,
    selectedAccessories: Set<VesselAccessory>,
    onThemeSelected: (AppTheme) -> Unit,
    onOpenAccent: () -> Unit,
    onOpenHomeStyle: () -> Unit,
    onOpenAccessories: () -> Unit,
    onOpenDarkMode: () -> Unit,
    onBack: () -> Unit,
) {
    PlatformBackHandler(onBack = onBack)
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { SettingsPageHeader("主题与外观", "界面风格、颜色与首页样式", onBack) }
        item {
            SettingsSection(title = "界面风格") {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "更换风格会恢复该风格的默认颜色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    AppTheme.entries.chunked(2).forEach { rowThemes ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowThemes.forEach { theme ->
                                ThemeOption(
                                    theme = theme,
                                    selected = selectedTheme == theme,
                                    onSelect = { onThemeSelected(theme) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowThemes.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        item {
            SettingsSection(title = "细节") {
                SettingsRow(title = "应用颜色", value = accentLabel, onClick = onOpenAccent)
                SettingsRow(title = "首页样式", value = selectedHomeStyle.label, onClick = onOpenHomeStyle)
                SettingsRow(
                    title = "杯子配饰",
                    value = accessorySummary(selectedAccessories),
                    onClick = onOpenAccessories,
                )
                SettingsRow(title = "深浅模式", value = darkMode.label, onClick = onOpenDarkMode)
            }
        }
    }
}

@Composable
private fun BackupSettingsPage(
    canUseFiles: Boolean,
    autoBackupEnabled: Boolean,
    autoBackupLabel: String?,
    backupMessage: String?,
    backupMessageIsError: Boolean,
    onCopyBackup: () -> Unit,
    onImportClipboard: () -> Unit,
    onExportFile: () -> Unit,
    onPickImportFile: () -> Unit,
    onToggleAutoBackup: () -> Unit,
    onBack: () -> Unit,
) {
    PlatformBackHandler(onBack = onBack)
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { SettingsPageHeader("备份与恢复", "记录较多时建议使用文件备份", onBack) }
        item {
            Text(
                "备份内容未加密，请妥善保存；剪贴板仅适合少量数据快速迁移。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canUseFiles) {
            item {
                SettingsSection(title = "文件备份") {
                    SettingsRow(title = "导出备份文件", value = "重装后可恢复", onClick = onExportFile)
                    SettingsRow(title = "从文件恢复", value = "选择备份文件", onClick = onPickImportFile)
                    SettingsRow(
                        title = "自动备份",
                        value = autoBackupLabel ?: "未开启",
                        onClick = onToggleAutoBackup,
                    )
                }
            }
        }
        item {
            SettingsSection(title = "剪贴板备份") {
                SettingsRow(title = "备份到剪贴板", value = "未加密 · 大记录请用文件", onClick = onCopyBackup)
                SettingsRow(title = "从剪贴板恢复", value = "未加密 · 少量数据", onClick = onImportClipboard)
            }
        }
        backupMessage?.let { message ->
            item {
                Text(
                    message,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (backupMessageIsError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }
    }
}

@Composable
private fun AboutSettingsPage(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var updateChecking by remember { mutableStateOf(false) }
    var updateCheckLabel by remember { mutableStateOf("当前 ${appVersion()}") }
    var updateVersion by remember { mutableStateOf<String?>(null) }
    var updateDownloadUrl by remember { mutableStateOf<String?>(null) }

    fun checkForUpdate() {
        if (updateChecking) return
        scope.launch {
            updateChecking = true
            updateCheckLabel = "检查中…"
            val info = runCatching { AppUpdateChecker.checkLatest() }.getOrNull()
            updateChecking = false
            when {
                info == null -> updateCheckLabel = "检查失败：网络不可用"
                AppUpdateChecker.isNewer(info.version, appVersion()) -> {
                    updateCheckLabel = "发现新版本"
                    updateVersion = info.version
                    updateDownloadUrl = info.url
                }

                else -> {
                    updateCheckLabel = "已是最新（${appVersion()}）"
                    updateVersion = null
                    updateDownloadUrl = null
                }
            }
        }
    }

    PlatformBackHandler(onBack = onBack)
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { SettingsPageHeader("关于与更新", "数据保存在本机，开源免费", onBack) }
        item {
            SettingsSection(title = "应用信息") {
                SettingsRow("数据保存", "全部保存在本机")
                SettingsRow("版本", appVersion())
                SettingsRow(
                    title = "项目主页",
                    value = "GitHub",
                    onClick = { openInBrowser(PROJECT_URL) },
                )
            }
        }
        item {
            SettingsSection(title = "更新") {
                SettingsRow(title = "检查更新", value = updateCheckLabel, onClick = { checkForUpdate() })
                if (updateDownloadUrl != null) {
                    SettingsRow(
                        title = "前往下载新版本",
                        value = updateVersion ?: "浏览器打开",
                        onClick = { openInBrowser(updateDownloadUrl!!) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentColorGrid(
    selectedTheme: AppTheme,
    selectedColor: Color?,
    onSelect: (Color?) -> Unit,
) {
    val defaultColor = selectedTheme.previewColors.first()
    val selectedHex = selectedColor?.toHexString()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppAccentColors.chunked(6).forEach { rowColors ->
            Row(modifier = Modifier.fillMaxWidth()) {
                rowColors.forEach { option ->
                    val color = option.color ?: defaultColor
                    val selected = if (option.color == null) {
                        selectedColor == null
                    } else {
                        option.color.toHexString().equals(selectedHex, ignoreCase = true)
                    }
                    AccentSwatch(
                        label = option.label,
                        color = color,
                        selected = selected,
                        onClick = { onSelect(option.color) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(6 - rowColors.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AccentSwatch(
    label: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = CircleShape,
                )
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color, CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "$label，已选择",
                        tint = if (color.luminance() > 0.5f) Color.Black.copy(alpha = 0.72f) else Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 设置行里显示的配饰摘要，例如"柠檬片、气泡"或"柠檬片、气泡 等 4 项" */
private fun accessorySummary(accessories: Set<VesselAccessory>): String {
    if (accessories.isEmpty()) return "不搭配饰"
    val labels = VesselAccessory.entries.filter { it in accessories }.map { it.label }
    return if (labels.size > 3) "${labels.take(3).joinToString("、")} 等 ${labels.size} 项"
    else labels.joinToString("、")
}

@Composable
private fun HomeStyleOption(
    style: HomeStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        animationSpec = tween(AppMotion.quick),
        label = "home-style-container",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(AppMotion.quick),
        label = "home-style-border",
    )
    Surface(
        modifier = modifier.pressClick(pressedScale = 0.97f, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = androidx.compose.foundation.BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            borderColor,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.height(80.dp), contentAlignment = Alignment.Center) {
                HomeStylePreview(style)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                style.label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun ThemeOption(
    theme: AppTheme,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceVariant.copy(
            alpha = if (selected) 0.72f else 0.36f,
        ),
        animationSpec = tween(AppMotion.quick),
        label = "theme-card-container",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(AppMotion.quick),
        label = "theme-card-border",
    )
    Surface(
        modifier = modifier
            .height(82.dp)
            .pressClick(pressedScale = 0.97f, onClick = onSelect),
        shape = RoundedCornerShape(15.dp),
        color = containerColor,
        border = androidx.compose.foundation.BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            borderColor,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    theme.previewColors.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(color, CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), CircleShape),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "当前主题",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                theme.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                theme.description,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppSection(title = title, content = content)
}

@Composable
private fun SettingsRow(
    title: String,
    value: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 标题按固有宽度显示，右侧的值再长也只会在自己的空间里换行，不会把标题挤成两行
            .height(IntrinsicSize.Min)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            title,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            value,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
