package io.github.yangwa85.watertick.reminder

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Vibrator
import android.provider.Settings
import io.github.yangwa85.watertick.AppContextHolder

actual fun canScheduleExactReminders(): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = AppContextHolder.context
        .getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return alarmManager.canScheduleExactAlarms()
}

actual fun requestExactReminderPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val context = AppContextHolder.context
    val intent = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

actual fun areRemindersNotificationsAllowed(): Boolean? {
    val context = AppContextHolder.context
    return context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
}

actual fun openReminderNotificationSettings() {
    val context = AppContextHolder.context
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

actual fun checkReminderPermissions(): ReminderPermissionCheck {
    val context = AppContextHolder.context
    val manager = context.getSystemService(NotificationManager::class.java)
    val vibrator = context.getSystemService(Vibrator::class.java)
    val powerManager = context.getSystemService(PowerManager::class.java)
    return ReminderPermissionCheck(
        notificationsAllowed = manager.areNotificationsEnabled(),
        exactAlarmAllowed = canScheduleExactReminders(),
        vibratorAvailable = vibrator?.hasVibrator(),
        channels = ReminderNotificationHelper.channelStates(context),
        batteryOptimizationIgnored = powerManager?.isIgnoringBatteryOptimizations(context.packageName),
    )
}

actual fun openBatteryOptimizationSettings() {
    val context = AppContextHolder.context
    // 优先弹「是否允许后台运行」的直连授权框，省得用户自己在列表里找
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val opened = runCatching { context.startActivity(direct) }.isSuccess
    if (!opened) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/**
 * 国产 ROM 的自启动管理页：不加入白名单时，锁屏或清理后台后闹钟会被直接杀掉。
 * 逐个尝试常见厂商的设置页，都打不开就退到应用详情。
 */
actual fun openAutoStartSettings(): Boolean {
    val context = AppContextHolder.context
    val candidates = listOf(
        // 小米 / 红米
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        // 华为 / 荣耀
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        // OPPO / realme
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        // vivo / iQOO
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        // 魅族
        "com.meizu.safe" to "com.meizu.safe.permission.SmartBGActivity",
    )
    candidates.forEach { (pkg, cls) ->
        val intent = Intent().setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    // 兜底：应用详情页，用户可以自己进省电策略
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(fallback) }.isSuccess
}

actual fun openReminderChannelSettings(): Boolean {
    val context = AppContextHolder.context
    ReminderNotificationHelper.ensureChannels(context)
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderNotificationHelper.CHANNEL)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(intent) }.isSuccess
}

actual fun reminderPermissionSettingsSupported(): Boolean = true
