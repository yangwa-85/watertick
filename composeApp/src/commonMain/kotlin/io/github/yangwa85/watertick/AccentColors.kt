package io.github.yangwa85.watertick

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

data class AccentColorOption(
    val label: String,
    val color: Color?,
)

val AppAccentColors = listOf(
    AccentColorOption("默认", null),
    AccentColorOption("珊瑚", Color(0xFFD84B45)),
    AccentColorOption("橘橙", Color(0xFFE47C3D)),
    AccentColorOption("琥珀", Color(0xFFD9A236)),
    AccentColorOption("草绿", Color(0xFF6FA644)),
    AccentColorOption("翠绿", Color(0xFF2CA667)),
    AccentColorOption("薄荷", Color(0xFF22A78A)),
    AccentColorOption("湖青", Color(0xFF188F9E)),
    AccentColorOption("晴空", Color(0xFF2F8FD0)),
    AccentColorOption("海蓝", Color(0xFF3A61BF)),
    AccentColorOption("紫藤", Color(0xFF8151B3)),
    AccentColorOption("樱粉", Color(0xFFD76490)),
)

fun Color.toHexString(): String {
    fun channel(value: Float): String =
        (value * 255).roundToInt().coerceIn(0, 255).toString(16).padStart(2, '0').uppercase()

    return "#${channel(red)}${channel(green)}${channel(blue)}"
}

fun parseHexColor(input: String): Color? {
    val clean = input.trim().removePrefix("#")
    if (clean.length != 6 || clean.any { it.digitToIntOrNull(16) == null }) return null
    val value = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or value)
}
