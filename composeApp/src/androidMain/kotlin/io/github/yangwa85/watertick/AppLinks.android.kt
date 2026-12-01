package io.github.yangwa85.watertick

import android.content.Intent
import android.net.Uri

actual fun openInBrowser(url: String): Boolean = runCatching {
    val context = AppContextHolder.context
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
}.getOrDefault(false)

actual fun appVersion(): String = runCatching {
    val context = AppContextHolder.context
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull() ?: "0.3.1-preview"
