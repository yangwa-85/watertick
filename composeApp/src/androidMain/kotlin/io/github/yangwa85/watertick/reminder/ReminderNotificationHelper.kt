package io.github.yangwa85.watertick.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import io.github.yangwa85.watertick.MainActivity
import io.github.yangwa85.watertick.R
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

object ReminderNotificationHelper {
    private const val NOTIFICATION_ID = 4101
    const val CHANNEL = "hydration_reminders"
    private const val CHANNELS_PREFIX = "hydration_reminders"
    private val vibrationPattern = longArrayOf(0L, 420L, 220L, 420L, 220L, 720L)
    private val soundAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        // 铃声、振动、静音仅在首次创建渠道时写入默认值，之后完全由系统渠道设置管理，
        // 重复调用不会覆盖用户在系统设置中的修改。
        val channel = NotificationChannel(
            CHANNEL,
            "喝水时刻提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "按提醒计划发送喝水通知"
            setSound(notificationSoundUri(context), soundAttributes)
            enableVibration(true)
            vibrationPattern = this@ReminderNotificationHelper.vibrationPattern
        }
        manager.createNotificationChannel(channel)

        manager.notificationChannels
            .filter { it.id.startsWith(CHANNELS_PREFIX) && it.id != CHANNEL }
            .forEach { manager.deleteNotificationChannel(it.id) }
    }

    fun channelStates(context: Context): List<ReminderChannelCheck> {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(CHANNEL)
        return listOf(
            ReminderChannelCheck(
                label = "喝水时刻提醒",
                importanceLabel = channel?.let { importanceLabel(it.importance) } ?: "未创建",
                soundEnabled = channel?.let { it.sound != null },
                vibrationEnabled = channel?.shouldVibrate(),
            ),
        )
    }

    private fun importanceLabel(importance: Int): String = when (importance) {
        NotificationManager.IMPORTANCE_NONE -> "已关闭"
        NotificationManager.IMPORTANCE_MIN -> "最低"
        NotificationManager.IMPORTANCE_LOW -> "低（静音）"
        NotificationManager.IMPORTANCE_DEFAULT -> "默认"
        NotificationManager.IMPORTANCE_HIGH -> "高"
        NotificationManager.IMPORTANCE_MAX -> "紧急"
        else -> "未知"
    }

    fun showReminder(
        context: Context,
        settings: ReminderSettings,
        totalMl: Int,
        goalMl: Int,
    ) {
        ensureChannels(context)
        val remaining = (goalMl - totalMl).coerceAtLeast(0)
        val planCup = if (settings.mode == ReminderMode.PLAN) {
            val zone = TimeZone.currentSystemDefault()
            val nowMinute = Clock.System.now().toLocalDateTime(zone).let { it.hour * 60 + it.minute }
            DrinkingPlan.slotAt(settings, goalMl, nowMinute)?.amountMl
                ?: DrinkingPlan.slots(settings, goalMl).firstOrNull()?.amountMl
        } else {
            null
        }
        val message = when {
            totalMl <= 0 -> if (planCup != null) {
                "按计划该喝一杯 $planCup ml 了"
            } else {
                "今天还没有喝水记录，先来一杯水吧"
            }
            planCup != null -> "该喝 $planCup ml 了，今天已喝 $totalMl ml，还差 $remaining ml"
            else -> "今天已喝 $totalMl ml，还差 $remaining ml 达成目标"
        }

        val openRecordFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        val contentIntent = PendingIntent.getActivity(
            context,
            4101,
            Intent(context, MainActivity::class.java).apply {
                flags = openRecordFlags
                putExtra(MainActivity.EXTRA_OPEN_RECORD, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(context, R.drawable.ic_notification_water)
        val snoozeMinutes = settings.snoozeMinutes
        val snoozeAction = Notification.Action.Builder(
            icon,
            "延后 $snoozeMinutes 分钟",
            PendingIntent.getBroadcast(
                context,
                4300,
                Intent(context, ReminderActionReceiver::class.java)
                    .setAction(ReminderActionReceiver.ACTION_SNOOZE)
                    .putExtra(ReminderActionReceiver.EXTRA_SNOOZE_MINUTES, snoozeMinutes),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).build()
        val amounts = settings.notificationAmounts
            .filter { it in 1..2000 }
            .distinct()
            .take(MAX_NOTIFICATION_AMOUNT_BUTTONS)
            .ifEmpty { DefaultNotificationAmounts }
        val recordActions = amounts.mapIndexed { index, amount ->
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                4200 + index,
                Intent(context, ReminderActionReceiver::class.java)
                    .setAction(ReminderActionReceiver.ACTION_RECORD_AMOUNT)
                    .putExtra(ReminderActionReceiver.EXTRA_AMOUNT_ML, amount),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            Notification.Action.Builder(icon, "$amount ml", pendingIntent).build()
        }
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_water)
            .setContentTitle("该喝水了")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
        // 「延后」放在第一个，保证在小屏通知上优先可见；水量按钮随后
        builder.addAction(snoozeAction)
        recordActions.forEach { builder.addAction(it) }

        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, builder.build())
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun notificationSoundUri(context: Context): Uri? {
        val defaultUri = runCatching {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }.getOrNull()

        return runCatching {
            val ringtoneManager = RingtoneManager(context)
            ringtoneManager.setType(RingtoneManager.TYPE_NOTIFICATION)
            val cursor = ringtoneManager.cursor
            cursor.use { c ->
                if (c.moveToFirst()) ringtoneManager.getRingtoneUri(c.position) else defaultUri
            }
        }.getOrNull() ?: defaultUri
    }
}
