package io.github.yangwa85.watertick

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.yangwa85.watertick.sync.SyncConfig
import io.github.yangwa85.watertick.sync.SyncOutcome
import io.github.yangwa85.watertick.sync.SyncPhase
import io.github.yangwa85.watertick.sync.SyncPreferences
import io.github.yangwa85.watertick.sync.SyncUiState
import kotlinx.coroutines.launch
import io.github.yangwa85.watertick.reminder.ReminderPriority
import io.github.yangwa85.watertick.sync.SyncDevice
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.math.abs
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * 云同步设置：自己的坚果云 WebDAV + 同步密码加密。
 * 不注册应用账号，不经过自建服务器。
 */
@Composable
fun SyncSettingsScreen(
    controller: io.github.yangwa85.watertick.sync.SyncController,
    onBack: () -> Unit,
) {
    val status by controller.status.collectAsState()
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(controller.config()) }
    var hint by remember { mutableStateOf<String?>(null) }
    var reminderPriority by remember {
        mutableStateOf(ReminderPriority.fromStorage(SyncPreferences.readReminderPriority()))
    }
    val missing = config.missingField

    // 同步结束后用状态卡展示结果，清掉“正在同步…”这类临时提示
    LaunchedEffect(status.phase) {
        if (status.phase != SyncPhase.SYNCING) hint = null
    }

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
                    Text("云同步", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "多设备共用一份记录和提醒",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Text(
                "数据先用同步密码加密，再存到你自己的云盘里。不需要注册账号，服务商也看不到喝水和提醒内容。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用同步", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (config.enabled) "记录后自动同步，打开 App 时也会同步一次" else "关闭时数据只保存在本机",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { enabled ->
                            config = config.copy(enabled = enabled)
                            controller.saveConfig(config)
                            hint = when {
                                !enabled -> "已关闭同步"
                                missing != null -> "还差：$missing"
                                else -> "正在同步…"
                            }
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
                SyncField(
                    label = "服务器地址",
                    value = config.serverUrl,
                    onValueChange = { config = config.copy(serverUrl = it) },
                    keyboardType = KeyboardType.Uri,
                )
                Spacer(Modifier.height(10.dp))
                SyncField(
                    label = "账号（坚果云登录邮箱）",
                    value = config.username,
                    onValueChange = { config = config.copy(username = it) },
                    keyboardType = KeyboardType.Email,
                )
                Spacer(Modifier.height(10.dp))
                SyncField(
                    label = "应用密码",
                    value = config.password,
                    onValueChange = { config = config.copy(password = it) },
                    password = true,
                )
                Spacer(Modifier.height(10.dp))
                SyncField(
                    label = "同步密码（至少 6 位，所有设备一致）",
                    value = config.passphrase,
                    onValueChange = { config = config.copy(passphrase = it) },
                    password = true,
                )
                Spacer(Modifier.height(10.dp))
                SyncField(
                    label = "云端文件夹",
                    value = config.folder,
                    onValueChange = { config = config.copy(folder = it) },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "文件夹需要先在云盘里建好，App 不会创建目录。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        // 首次配置时用户常常忘记打开开关，保存即视为要启用同步
                        val autoEnabled = !config.enabled
                        val next = if (autoEnabled) config.copy(enabled = true) else config
                        config = next
                        controller.saveConfig(next)
                        hint = when {
                            missing != null -> "还差：$missing"
                            autoEnabled -> "已自动开启同步，正在同步…"
                            else -> "正在同步…"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    enabled = missing == null,
                ) {
                    Text("保存并同步")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { config = config.copy(serverUrl = SyncConfig.DEFAULT_SERVER) },
                    ) {
                        Text("恢复默认服务器")
                    }
                    Spacer(Modifier.weight(1f))
                    if (config.enabled) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    hint = when (val outcome = controller.syncNow()) {
                                        is SyncOutcome.Success -> "同步完成"
                                        is SyncOutcome.Failure -> outcome.message
                                    }
                                }
                            },
                        ) {
                            Text("立即同步")
                        }
                    }
                }
                hint?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        item { SyncStatusCard(status = status) }

        item {
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Text("提醒主设备", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "同一条提醒只让主设备响。从设备晚 25 秒核对云端标记，主设备离线时仍会补响；两台设备请选择同一策略。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderPriority.entries.forEach { option ->
                        FilterChip(
                            selected = reminderPriority == option,
                            onClick = {
                                reminderPriority = option
                                SyncPreferences.writeReminderPriority(option.storageValue)
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
            }
        }

        item { SyncHelpCard() }
    }
}

@Composable
private fun SyncField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
    )
}

@Composable
private fun SyncStatusCard(status: SyncUiState) {
    val (icon, tint) = when (status.phase) {
        SyncPhase.DISABLED -> Icons.Rounded.CloudOff to MaterialTheme.colorScheme.onSurfaceVariant
        SyncPhase.SYNCING -> Icons.Rounded.CloudSync to MaterialTheme.colorScheme.primary
        SyncPhase.IDLE -> Icons.Rounded.CloudDone to MaterialTheme.colorScheme.primary
        SyncPhase.FAILED -> Icons.Rounded.CloudOff to MaterialTheme.colorScheme.error
    }
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (status.phase == SyncPhase.FAILED) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(status.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    statusDetail(status),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        status.conflictNotice?.let { notice ->
            Spacer(Modifier.height(10.dp))
            Text(
                notice,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        status.message?.takeIf { status.phase == SyncPhase.FAILED }?.let { message ->
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val recentDevices = status.devices.filter {
            nowMs - it.lastSeenAtEpochMs <= DEVICE_ACTIVE_WINDOW_MS
        }
        if (recentDevices.isNotEmpty()) {
            Text(
                "近 30 天有 ${recentDevices.size} 台设备同步过 · ${deviceSummary(recentDevices)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
        }
        status.clockOffsetMs?.let { offset ->
            Text(
                clockOffsetLabel(offset),
                style = MaterialTheme.typography.labelMedium,
                color = if (abs(offset) > 60_000L) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(
            "本机标识 ${SyncPreferences.readDeviceId().take(8)} · 云端目录 sync/v1",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
    }
}

private fun statusDetail(status: SyncUiState): String = when (status.phase) {
    SyncPhase.DISABLED -> "数据只保存在本机"
    SyncPhase.SYNCING -> "正在与云端合并数据…"
    SyncPhase.IDLE -> status.lastSyncAtEpochMs?.let { "上次同步 ${formatSyncTime(it)}" } ?: "已开启，还没有同步过"
    SyncPhase.FAILED -> status.lastSyncAtEpochMs?.let { "上次成功 ${formatSyncTime(it)}" } ?: "还没有成功同步过"
}

private fun formatSyncTime(epochMs: Long): String {
    val time = Instant.fromEpochMilliseconds(epochMs)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    val hour = time.hour.toString().padStart(2, '0')
    val minute = time.minute.toString().padStart(2, '0')
    return "${time.monthNumber}月${time.dayOfMonth}日 $hour:$minute"
}

private const val DEVICE_ACTIVE_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

private fun deviceSummary(devices: List<SyncDevice>): String =
    devices.groupingBy {
        when {
            it.platform.contains("Windows", ignoreCase = true) -> "Windows"
            it.platform.contains("Android", ignoreCase = true) -> "Android"
            else -> it.platform
        }
    }.eachCount().entries.joinToString("、") { "${it.key} × ${it.value}" }

private fun clockOffsetLabel(offsetMs: Long): String {
    val seconds = (abs(offsetMs) + 500) / 1000
    return when {
        seconds <= 2 -> "本机时钟与云端一致"
        offsetMs > 0 -> "本机时钟比云端慢约 $seconds 秒"
        else -> "本机时钟比云端快约 $seconds 秒"
    }
}

@Composable
private fun SyncHelpCard() {
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Text("第一次使用（以坚果云为例）", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        SyncStep("1", "登录坚果云网页版 → 账户信息 → 安全选项 → 添加应用密码")
        SyncStep("2", "在「我的文件」里新建一个文件夹，名字填到上面的「云端文件夹」")
        SyncStep("3", "服务器地址保持默认 https://dav.jianguoyun.com/dav/")
        SyncStep("4", "其他设备填写同一套账号、应用密码和同步密码")
        Spacer(Modifier.height(10.dp))
        Text(
            "说明：应用密码不是登录密码，可随时在坚果云里吊销。同步密码忘记后云端数据无法读取，" +
                "但本机数据不受影响；在云盘里删除「sync」文件夹（以及旧的 heshui-sync-v1.bin）再同步一次，" +
                "会按当前同步密码重新生成。旧版单文件会在首次同步时自动迁移，其他设备请一并升级。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SyncStep(index: String, text: String) {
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
