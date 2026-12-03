package io.github.yangwa85.watertick.reminder

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val DefaultNotificationAmounts = listOf(100, 200, 300)
const val MAX_NOTIFICATION_AMOUNT_BUTTONS = 3

@Serializable
enum class ReminderMode {
    /** 计划：按目标水量自动排出全天喝水时间点（默认） */
    PLAN,
    FIXED,
    INTERVAL,
    PROGRESS,
}

val ProgressReminderPercentages = listOf(10, 15, 20, 25, 30, 50)

/** 通知/弹窗上「延后」可选的时长（分钟） */
val SnoozeOptions = listOf(5, 10, 15, 30)

/**
 * 计划模式的提醒间隔档位（分钟）。
 * 间隔越短提醒越密，适合结石、痛风等需要多饮水的情况；
 * 一般人群 60–90 分钟即可。
 */
val PlanIntervals = listOf(30, 45, 60, 90, 120)

@Serializable
data class ReminderSettings(
    val enabled: Boolean = false,
    val mode: ReminderMode = ReminderMode.INTERVAL,
    val intervalMinutes: Int = 60,
    val progressPercent: Int = 25,
    /** 计划模式的提醒间隔，决定全天杯数；每杯水量由目标均分得出 */
    val planIntervalMinutes: Int = 60,
    /** 用户手动改过的时间点；为空时按目标自动排布 */
    val planTimes: List<Int> = emptyList(),
    val resetAfterDrink: Boolean = true,
    val stopAtGoal: Boolean = true,
    val quietAfterDrink: Boolean = true,
    val lunchQuiet: Boolean = true,
    val lunchStartMinutes: Int = 12 * 60,
    val lunchEndMinutes: Int = 13 * 60 + 30,
    val localEnabled: Boolean = true,
    val notificationAmounts: List<Int> = DefaultNotificationAmounts,
    /** 点「延后」时顺延的分钟数；只影响本次提醒，不改变常规间隔 */
    val snoozeMinutes: Int = 10,
    // 早上起床后开始、睡前结束，覆盖大部分人清醒的时间段
    val activeStartMinutes: Int = 7 * 60,
    val activeEndMinutes: Int = 22 * 60,
    val selectedDays: Set<Int> = (1..7).toSet(),
    val fixedTimes: List<Int> = listOf(8 * 60, 9 * 60 + 30, 11 * 60, 14 * 60, 15 * 60 + 30, 17 * 60, 19 * 60, 21 * 60),
    val pausedOnEpochDay: Long? = null,
)

object ReminderSettingsCodec {
    /** 提醒计划在同步设置里的键 */
    const val SETTING_KEY = "reminder_settings_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun decode(raw: String?): ReminderSettings? =
        raw?.let { runCatching { json.decodeFromString<ReminderSettings>(it) }.getOrNull() }
            ?.let { settings ->
                val amounts = settings.notificationAmounts
                    .filter { it in 1..2000 }
                    .distinct()
                    .take(MAX_NOTIFICATION_AMOUNT_BUTTONS)
                val progress = ProgressReminderPercentages
                    .minByOrNull { kotlin.math.abs(it - settings.progressPercent) }
                    ?: 25
                val normalized = settings.copy(
                    notificationAmounts = amounts.ifEmpty { DefaultNotificationAmounts },
                    progressPercent = progress,
                    snoozeMinutes = settings.snoozeMinutes.coerceIn(
                        SnoozeOptions.first(),
                        SnoozeOptions.last(),
                    ),
                    planIntervalMinutes = settings.planIntervalMinutes.coerceIn(15, 240),
                    planTimes = settings.planTimes
                        .filter { it in 0 until 24 * 60 }
                        .distinct()
                        .sorted(),
                    lunchStartMinutes = settings.lunchStartMinutes.coerceIn(0, 23 * 60 + 59),
                    lunchEndMinutes = settings.lunchEndMinutes.coerceIn(1, 24 * 60),
                )
                normalized
            }

    fun encode(settings: ReminderSettings): String =
        json.encodeToString(settings)
}
