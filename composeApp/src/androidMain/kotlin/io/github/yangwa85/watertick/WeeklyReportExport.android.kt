package io.github.yangwa85.watertick

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

actual suspend fun exportWeeklyReportPng(
    image: ImageBitmap,
    fileName: String,
): WeeklyReportExportResult {
    val context = AppContextHolder.context
    return withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                val ok = image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) error("PNG 编码失败")
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            withContext(Dispatchers.Main) {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(send, "分享喝水周报").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            WeeklyReportExportResult(true, "周报图已生成，可在分享面板保存或发送")
        }.getOrElse { error ->
            WeeklyReportExportResult(false, "生成失败：${error.message ?: "未知错误"}")
        }
    }
}
