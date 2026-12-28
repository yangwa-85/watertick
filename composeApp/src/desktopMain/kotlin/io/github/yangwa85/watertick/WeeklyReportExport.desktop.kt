package io.github.yangwa85.watertick

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.imageio.ImageIO

actual suspend fun exportWeeklyReportPng(
    image: ImageBitmap,
    fileName: String,
): WeeklyReportExportResult = withContext(Dispatchers.Main) {
    runCatching {
        val awtImage = image.toAwtImage()
        val dialog = FileDialog(null as Frame?, "保存周报图", FileDialog.SAVE)
        dialog.file = fileName
        dialog.isVisible = true
        val directory = dialog.directory
        val name = dialog.file
        if (directory == null || name == null) {
            WeeklyReportExportResult(false, "已取消保存")
        } else {
            val target = File(directory, if (name.endsWith(".png", ignoreCase = true)) name else "$name.png")
            ImageIO.write(awtImage, "png", target)
            WeeklyReportExportResult(true, "周报图已保存：${target.name}")
        }
    }.getOrElse { error ->
        WeeklyReportExportResult(false, "保存失败：${error.message ?: "未知错误"}")
    }
}
