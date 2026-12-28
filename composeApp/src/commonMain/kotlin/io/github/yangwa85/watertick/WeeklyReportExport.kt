package io.github.yangwa85.watertick

import androidx.compose.ui.graphics.ImageBitmap

data class WeeklyReportExportResult(
    val success: Boolean,
    val message: String,
)

/** 把周报卡片导出为 PNG：桌面端弹出保存对话框，Android 端打开系统分享面板。 */
expect suspend fun exportWeeklyReportPng(
    image: ImageBitmap,
    fileName: String,
): WeeklyReportExportResult
