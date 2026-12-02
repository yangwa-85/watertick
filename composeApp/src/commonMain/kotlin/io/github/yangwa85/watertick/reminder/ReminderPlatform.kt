package io.github.yangwa85.watertick.reminder

import androidx.compose.runtime.Composable

expect object ReminderAlarmScheduler {
    fun scheduleNext(triggerAtEpochMillis: Long?)

    /** 从设备延迟核对：Android 需要再排一次闹钟，桌面端在自己的调度协程里延迟 */
    fun scheduleDelayedCheck(triggerAtEpochMillis: Long, slotKey: Long)
}

expect fun canScheduleExactReminders(): Boolean?

expect fun requestExactReminderPermission()

expect fun areRemindersNotificationsAllowed(): Boolean?

expect fun openReminderNotificationSettings()

@Composable
expect fun EnsureReminderNotificationPermission(enabled: Boolean)

data class ReminderChannelCheck(
    val label: String,
    val importanceLabel: String,
    val soundEnabled: Boolean?,
    val vibrationEnabled: Boolean?,
)

data class ReminderPermissionCheck(
    val notificationsAllowed: Boolean?,
    val exactAlarmAllowed: Boolean?,
    val vibratorAvailable: Boolean?,
    val channels: List<ReminderChannelCheck>,
    val batteryOptimizationIgnored: Boolean? = null,
)

expect fun checkReminderPermissions(): ReminderPermissionCheck

expect fun openReminderChannelSettings(): Boolean

expect fun openBatteryOptimizationSettings()

/** 打开国产 ROM 的自启动/后台运行管理页；返回是否成功打开 */
expect fun openAutoStartSettings(): Boolean

/** 当前平台是否提供系统级提醒权限设置入口；桌面端没有，相关按钮需禁用 */
expect fun reminderPermissionSettingsSupported(): Boolean
