package io.github.yangwa85.watertick

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.prefs.Preferences

private const val KEY_AUTO_PATH = "auto_backup_path"
private const val KEY_AUTO_AT = "auto_backup_at"

private fun backupPrefs(): Preferences =
    Preferences.userRoot().node("io/github/yangwa85/watertick/backup_files")

private fun autoBackupLabel(): String? {
    val prefs = backupPrefs()
    if (prefs.get(KEY_AUTO_PATH, null).isNullOrBlank()) return null
    val at = prefs.getLong(KEY_AUTO_AT, 0L)
    if (at <= 0L) return "已开启"
    val time = SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date(at))
    return "已开启 · 最近 $time"
}

private fun writeBackupFile(target: File, content: String): Boolean = runCatching {
    target.absoluteFile.parentFile?.mkdirs()
    val tmp = File(target.absoluteFile.parentFile, "${target.name}.tmp")
    tmp.writeText(content, Charsets.UTF_8)
    if (target.exists() && !target.delete()) {
        tmp.delete()
        return false
    }
    if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
    }
    true
}.getOrDefault(false)

actual fun hasAutoBackupTarget(): Boolean = runCatching {
    !backupPrefs().get(KEY_AUTO_PATH, null).isNullOrBlank()
}.getOrDefault(false)

actual fun writeAutoBackupIfEnabled(json: String): Boolean = runCatching {
    val prefs = backupPrefs()
    val path = prefs.get(KEY_AUTO_PATH, null)?.takeIf { it.isNotBlank() } ?: return false
    if (!writeBackupFile(File(path), json)) return false
    prefs.putLong(KEY_AUTO_AT, System.currentTimeMillis())
    true
}.getOrDefault(false)

@Composable
actual fun rememberBackupFileActions(
    onMessage: (message: String, isError: Boolean) -> Unit,
    onImportContent: (content: String) -> Unit,
    onAutoBackupChanged: (enabled: Boolean) -> Unit,
): BackupFileActions {
    var autoEnabled by remember { mutableStateOf(hasAutoBackupTarget()) }
    var autoLabel by remember { mutableStateOf(autoBackupLabel()) }

    fun chooseSave(title: String, defaultName: String): File? = runCatching {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = defaultName
        dialog.isVisible = true
        val directory = dialog.directory ?: return null
        val name = dialog.file ?: return null
        File(directory, name)
    }.getOrNull()

    fun chooseOpen(title: String): File? = runCatching {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.setFilenameFilter { _, name ->
            name.endsWith(".json", ignoreCase = true) || name.endsWith(".txt", ignoreCase = true)
        }
        dialog.isVisible = true
        val directory = dialog.directory ?: return null
        val name = dialog.file ?: return null
        File(directory, name)
    }.getOrNull()

    return BackupFileActions(
        canUseFiles = true,
        autoBackupEnabled = autoEnabled,
        autoBackupLabel = if (autoEnabled) autoLabel else null,
        exportToFile = { content ->
            val stamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
            val file = chooseSave("导出备份", "heshui-backup-$stamp.json")
            if (file == null) {
                onMessage("已取消导出", false)
            } else if (writeBackupFile(file, content)) {
                onMessage("备份已导出：${file.name}", false)
            } else {
                onMessage("导出失败，请换个位置重试", true)
            }
        },
        pickImportFile = {
            val file = chooseOpen("选择备份文件")
            if (file == null) {
                onMessage("已取消选择", false)
            } else {
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                if (text.isNullOrBlank()) {
                    onMessage("读取备份文件失败", true)
                } else {
                    onImportContent(text)
                }
            }
        },
        enableAutoBackup = { content ->
            val file = chooseSave("选择自动备份文件", "heshui-auto-backup.json")
            if (file == null) {
                onMessage("已取消开启自动备份", false)
            } else if (writeBackupFile(file, content)) {
                backupPrefs().apply {
                    put(KEY_AUTO_PATH, file.absolutePath)
                    putLong(KEY_AUTO_AT, System.currentTimeMillis())
                }
                autoEnabled = true
                autoLabel = autoBackupLabel()
                onAutoBackupChanged(true)
                onMessage("已开启自动备份，数据变化时会自动写入", false)
            } else {
                onMessage("开启自动备份失败，请重试", true)
            }
        },
        disableAutoBackup = {
            backupPrefs().apply {
                remove(KEY_AUTO_PATH)
                remove(KEY_AUTO_AT)
            }
            autoEnabled = false
            autoLabel = null
            onAutoBackupChanged(false)
            onMessage("已关闭自动备份", false)
        },
    )
}
