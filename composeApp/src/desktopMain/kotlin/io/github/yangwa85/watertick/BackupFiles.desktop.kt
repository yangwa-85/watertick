package io.github.yangwa85.watertick

import androidx.compose.runtime.Composable

// 桌面端暂不支持选文件备份，界面会隐藏相关入口，仍可用剪贴板备份
actual fun hasAutoBackupTarget(): Boolean = false

actual fun writeAutoBackupIfEnabled(json: String): Boolean = false

@Composable
actual fun rememberBackupFileActions(
    onMessage: (message: String, isError: Boolean) -> Unit,
    onImportContent: (content: String) -> Unit,
    onAutoBackupChanged: (enabled: Boolean) -> Unit,
): BackupFileActions = BackupFileActions(
    canUseFiles = false,
    autoBackupEnabled = false,
    autoBackupLabel = null,
    exportToFile = {},
    pickImportFile = {},
    enableAutoBackup = {},
    disableAutoBackup = {},
)
