package io.github.yangwa85.watertick.widget

import android.appwidget.AppWidgetProvider
import io.github.yangwa85.watertick.R

/** 四种小部件的注册信息：一个样式对应一个 Provider，桌面里可以各放各的 */
enum class WidgetKind(
    val providerClass: Class<out AppWidgetProvider>,
    val layoutId: Int,
) {
    RING(WaterRingWidgetProvider::class.java, R.layout.widget_water_ring),
    OVERVIEW(HeshuiWaterWidgetProvider::class.java, R.layout.widget_hydration),
    RECORDS(WaterRecordsWidgetProvider::class.java, R.layout.widget_records),
    QUICK(WaterQuickWidgetProvider::class.java, R.layout.widget_quick),
}
