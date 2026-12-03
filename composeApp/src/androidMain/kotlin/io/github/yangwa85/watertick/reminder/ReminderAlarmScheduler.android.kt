package io.github.yangwa85.watertick.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.yangwa85.watertick.AppContextHolder
import io.github.yangwa85.watertick.MainActivity

actual object ReminderAlarmScheduler {
    private const val ALARM_REQUEST_CODE = 4101
    private const val SHOW_REQUEST_CODE = 4102
    private const val DELAYED_REQUEST_CODE = 4103
    private const val SNOOZE_REQUEST_CODE = 4104

    actual fun scheduleNext(triggerAtEpochMillis: Long?) {
        val context = AppContextHolder.context
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = alarmPendingIntent(context, triggerAtEpochMillis ?: 0L)

        if (triggerAtEpochMillis == null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            return
        }

        if (triggerAtEpochMillis <= System.currentTimeMillis()) return

        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (exactAllowed) {
            // 用系统闹钟类型：不受 Doze 限制，锁屏后也能准点唤醒。
            // 部分国产 ROM 只对"闹钟类"放行，这一点比 setExactAndAllowWhileIdle 更可靠。
            try {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtEpochMillis, showPendingIntent(context)),
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
                // 权限被回收时退回普通精确闹钟
            }
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtEpochMillis,
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
                // 继续往下走非精确闹钟
            }
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtEpochMillis,
                pendingIntent,
            )
        }
    }

    /** 从设备的延迟核对：排一次独立闹钟，避免覆盖下一轮正常提醒 */
    actual fun scheduleDelayedCheck(triggerAtEpochMillis: Long, slotKey: Long) {
        val context = AppContextHolder.context
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = alarmPendingIntent(
            context = context,
            slotKey = slotKey,
            requestCode = DELAYED_REQUEST_CODE,
            delayed = true,
        )
        if (triggerAtEpochMillis <= System.currentTimeMillis()) return
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (exactAllowed) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtEpochMillis,
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
                // 退回非精确闹钟
            }
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtEpochMillis,
                pendingIntent,
            )
        }
    }

    /** 延后提醒：单独一条闹钟，不覆盖下一轮正常提醒；不写标记、不参与跨设备去重 */
    actual fun scheduleSnooze(triggerAtEpochMillis: Long) {
        val context = AppContextHolder.context
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = snoozePendingIntent(context)
        alarmManager.cancel(pendingIntent)
        if (triggerAtEpochMillis <= System.currentTimeMillis()) return

        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (exactAllowed) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtEpochMillis,
                    pendingIntent,
                )
                return
            } catch (_: SecurityException) {
                // 退回非精确闹钟
            }
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtEpochMillis,
                pendingIntent,
            )
        }
    }

    actual fun cancelSnooze() {
        val context = AppContextHolder.context
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = snoozePendingIntent(context)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun snoozePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            SNOOZE_REQUEST_CODE,
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_TRIGGER)
                .putExtra(ReminderAlarmReceiver.EXTRA_SNOOZE, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** 点击状态栏闹钟图标时打开应用 */
    private fun showPendingIntent(context: Context): PendingIntent {        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            SHOW_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 本轮提醒的计划触发时间会作为 extra 传给接收器，用于跨设备提醒去重 */
    private fun alarmPendingIntent(
        context: Context,
        slotKey: Long,
        requestCode: Int = ALARM_REQUEST_CODE,
        delayed: Boolean = false,
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(ReminderAlarmReceiver.ACTION_TRIGGER)
            .putExtra(ReminderAlarmReceiver.EXTRA_SLOT_KEY, slotKey)
            .putExtra(ReminderAlarmReceiver.EXTRA_DELAYED, delayed)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
