package io.github.yangwa85.watertick

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BACKUP_PREFS = "backup_files"
private const val KEY_AUTO_URI = "auto_backup_uri"
private const val KEY_AUTO_AT = "auto_backup_at"

private fun backupPrefs(context: Context): android.content.SharedPreferences =
    context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)

/** 自动备份要在多次启动间复用同一个文件，需要可持久化的读写授权 */
private class CreatePersistableDocument(mimeType: String) :
    ActivityResultContracts.CreateDocument(mimeType) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).apply {
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
}

private fun autoBackupLabel(context: Context): String? {
    val prefs = backupPrefs(context)
    if (prefs.getString(KEY_AUTO_URI, null) == null) return null
    val at = prefs.getLong(KEY_AUTO_AT, 0L)
    if (at <= 0L) return "已开启"
    val time = SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date(at))
    return "已开启 · 最近 $time"
}

actual fun hasAutoBackupTarget(): Boolean = runCatching {
    backupPrefs(AppContextHolder.context).getString(KEY_AUTO_URI, null) != null
}.getOrDefault(false)

actual fun writeAutoBackupIfEnabled(json: String): Boolean = runCatching {
    val context = AppContextHolder.context
    val prefs = backupPrefs(context)
    val uri = prefs.getString(KEY_AUTO_URI, null)?.let(Uri::parse) ?: return false
    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
        out.write(json.toByteArray(Charsets.UTF_8))
    } ?: return false
    prefs.edit().putLong(KEY_AUTO_AT, System.currentTimeMillis()).apply()
    true
}.getOrDefault(false)

@Composable
actual fun rememberBackupFileActions(
    onMessage: (message: String, isError: Boolean) -> Unit,
    onImportContent: (content: String) -> Unit,
    onAutoBackupChanged: (enabled: Boolean) -> Unit,
): BackupFileActions {
    val context = LocalContext.current
    var autoEnabled by remember { mutableStateOf(hasAutoBackupTarget()) }
    var autoLabel by remember { mutableStateOf(autoBackupLabel(context)) }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var pendingAuto by remember { mutableStateOf<String?>(null) }

    fun writeTo(uri: Uri, content: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } != null
    }.getOrDefault(false)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val content = pendingExport
        pendingExport = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        if (writeTo(uri, content)) {
            onMessage("备份已导出，重装后可从这里恢复", false)
        } else {
            onMessage("导出失败，请换个位置重试", true)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            onMessage("读取备份文件失败", true)
        } else {
            onImportContent(text)
        }
    }

    val autoLauncher = rememberLauncherForActivityResult(
        contract = CreatePersistableDocument("application/json"),
    ) { uri ->
        val content = pendingAuto
        pendingAuto = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            writeTo(uri, content)
        }.getOrDefault(false)
        if (ok) {
            backupPrefs(context).edit()
                .putString(KEY_AUTO_URI, uri.toString())
                .putLong(KEY_AUTO_AT, System.currentTimeMillis())
                .apply()
            autoEnabled = true
            autoLabel = autoBackupLabel(context)
            onAutoBackupChanged(true)
            onMessage("已开启自动备份，数据变化时会自动写入", false)
        } else {
            onMessage("开启自动备份失败，请重试", true)
        }
    }

    return BackupFileActions(
        canUseFiles = true,
        autoBackupEnabled = autoEnabled,
        autoBackupLabel = autoLabel,
        exportToFile = { content ->
            pendingExport = content
            val stamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
            exportLauncher.launch("heshui-backup-$stamp.json")
        },
        pickImportFile = {
            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        },
        enableAutoBackup = { content ->
            pendingAuto = content
            autoLauncher.launch("heshui-auto-backup.json")
        },
        disableAutoBackup = {
            runCatching {
                backupPrefs(context).getString(KEY_AUTO_URI, null)
                    ?.let(Uri::parse)
                    ?.let { uri ->
                        context.contentResolver.releasePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
            }
            backupPrefs(context).edit().remove(KEY_AUTO_URI).remove(KEY_AUTO_AT).apply()
            autoEnabled = false
            autoLabel = null
            onAutoBackupChanged(false)
            onMessage("已关闭自动备份", false)
        },
    )
}
