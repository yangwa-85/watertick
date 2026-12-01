package io.github.yangwa85.watertick

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import io.github.yangwa85.watertick.widget.HeshuiWaterWidgetProvider
import io.github.yangwa85.watertick.widget.WaterQuickWidgetProvider
import io.github.yangwa85.watertick.widget.WaterRecordsWidgetProvider
import io.github.yangwa85.watertick.widget.WaterRingWidgetProvider

actual fun isHomeWidgetPinSupported(): Boolean = runCatching {
    AppWidgetManager.getInstance(AppContextHolder.context).isRequestPinAppWidgetSupported()
}.getOrDefault(false)

actual fun requestHomeWidgetPin(kind: HomeWidgetKind): Boolean {
    val supported = isHomeWidgetPinSupported()
    if (!supported) return false
    val provider = when (kind) {
        HomeWidgetKind.RING -> WaterRingWidgetProvider::class.java
        HomeWidgetKind.OVERVIEW -> HeshuiWaterWidgetProvider::class.java
        HomeWidgetKind.RECORDS -> WaterRecordsWidgetProvider::class.java
        HomeWidgetKind.QUICK -> WaterQuickWidgetProvider::class.java
    }
    return runCatching {
        val context = AppContextHolder.context
        AppWidgetManager.getInstance(context)
            .requestPinAppWidget(ComponentName(context, provider), null, null)
    }.getOrDefault(false)
}
