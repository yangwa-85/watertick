package io.github.yangwa85.watertick

/** 可以添加到桌面（或 Windows 桌面小工具）的小部件样式 */
enum class HomeWidgetKind(
    val id: String,
    val title: String,
    val summary: String,
    val size: String,
) {
    RING("ring", "今日水位", "大号百分比、已喝与还差", "2 × 2"),
    OVERVIEW("overview", "今日概览", "进度条加三个一键记录按钮", "4 × 2"),
    RECORDS("records", "今日记录", "今天最近四杯的时间与容量", "4 × 3"),
    QUICK("quick", "一键记录", "100 / 200 / 300 ml 直接记", "4 × 1"),
}

/** 当前平台是否支持「在应用内一键添加到桌面」 */
expect fun isHomeWidgetPinSupported(): Boolean

/** 请求把指定样式的小部件添加到桌面；返回是否成功发起请求 */
expect fun requestHomeWidgetPin(kind: HomeWidgetKind): Boolean
