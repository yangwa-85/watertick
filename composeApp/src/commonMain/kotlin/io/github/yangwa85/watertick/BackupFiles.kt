package io.github.yangwa85.watertick

import androidx.compose.runtime.Composable

/**
 * 备份文件相关操作。重装应用会清掉本机数据，
 * 把备份写到用户选定的文件里就能跨安装保留。
 */
class BackupFileActions(
    /** 当前平台是否支持选文件（桌面端暂不支持） */
    val canUseFiles: Boolean,
    val autoBackupEnabled: Boolean,
    /** 例如「已开启 · 最近 11/29 20:10」 */
    val autoBackupLabel: String?,
    /** 导出备份到用户选择的位置 */
    val exportToFile: (content: String) -> Unit,
    /** 选择备份文件并读回 */
    val pickImportFile: () -> Unit,
    /** 选定一个文件作为自动备份目标，并立即写入一次 */
    val enableAutoBackup: (content: String) -> Unit,
    val disableAutoBackup: () -> Unit,
)

@Composable
expect fun rememberBackupFileActions(
    onMessage: (message: String, isError: Boolean) -> Unit,
    onImportContent: (content: String) -> Unit,
    onAutoBackupChanged: (enabled: Boolean) -> Unit,
): BackupFileActions

/** 数据变化后调用：如果开了自动备份就把最新内容写进目标文件 */
expect fun writeAutoBackupIfEnabled(json: String): Boolean

expect fun hasAutoBackupTarget(): Boolean
