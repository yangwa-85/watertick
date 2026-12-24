package io.github.yangwa85.watertick.reminder

import androidx.compose.runtime.Composable
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.sync.SyncEngine
import io.github.yangwa85.watertick.sync.SyncPreferences
import java.awt.SystemTray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

actual object ReminderAlarmScheduler {
    private const val MIN_NOTIFICATION_DELAY_MS = 1_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var scheduledJob: Job? = null

    /** 「延后」的补提醒单独一个协程，不影响下一轮正常提醒 */
    private var snoozeJob: Job? = null

    /** 本轮提醒对应的计划触发时间，用于跨设备提醒去重 */
    private var lastSlotKey: Long = 0L

    actual fun scheduleNext(triggerAtEpochMillis: Long?) {
        lastSlotKey = triggerAtEpochMillis ?: 0L
        val previousJob = scheduledJob
        scheduledJob = null
        previousJob?.cancel()

        if (triggerAtEpochMillis == null) return
        val now = Clock.System.now().toEpochMilliseconds()
        val delayMs = (triggerAtEpochMillis - now).coerceAtLeast(MIN_NOTIFICATION_DELAY_MS)

        scheduledJob = scope.launch {
            delay(delayMs)
            if (!isActive) return@launch
            showReminderNow()
        }
    }

    /** 桌面端的延迟核对直接在 showReminderNow 里 delay，无需额外排程 */
    actual fun scheduleDelayedCheck(triggerAtEpochMillis: Long, slotKey: Long) = Unit

    actual fun scheduleSnooze(triggerAtEpochMillis: Long) {
        snoozeJob?.cancel()
        val now = Clock.System.now().toEpochMilliseconds()
        val delayMs = (triggerAtEpochMillis - now).coerceAtLeast(MIN_NOTIFICATION_DELAY_MS)
        snoozeJob = scope.launch {
            delay(delayMs)
            if (!isActive) return@launch
            showReminderNow(snooze = true)
        }
    }

    actual fun cancelSnooze() {
        snoozeJob?.cancel()
        snoozeJob = null
    }

    private suspend fun showReminderNow(snooze: Boolean = false) {
        try {
            // 错峰：从设备晚 25 秒再核对，给主设备留出上传标记的时间；延后提醒是本机主动要求，不再等待
            if (!snooze) {
                val priority = ReminderPriority.fromStorage(SyncPreferences.readReminderPriority())
                if (!ReminderPriorityPolicy.isPrimary(priority)) {
                    delay(ReminderPriorityPolicy.SECONDARY_DELAY_MS)
                }
            }
            val repository = AppContainer.repository
            val settings = repository.reminderSettings.first()
            val entries = repository.entries.first()
            val goal = repository.dailyGoal.first()
            val now = Clock.System.now()
            val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val nowMs = now.toEpochMilliseconds()
            val myDeviceId = SyncPreferences.readDeviceId()

            // 跨设备去重：本轮提醒已由其他设备弹出时本机跳过；查询失败则正常提醒。
            // 延后提醒是本机用户主动要求的，不参与跨设备去重。
            var suppressed = false
            val config = SyncPreferences.readConfig()
            if (!snooze && config.enabled && config.isConfigured) {
                val localMark = repository.reminderMark()
                if (ReminderDedup.shouldSuppress(myDeviceId, lastSlotKey, localMark, nowMs)) {
                    suppressed = true
                } else {
                    val remoteMark = SyncEngine(repository).fetchRemoteMark(config)
                    suppressed = ReminderDedup.shouldSuppress(myDeviceId, lastSlotKey, remoteMark, nowMs)
                }
            }

            val shouldShow = ReminderPlanner.shouldShowProgressReminder(
                settings = settings,
                at = now,
                entries = entries,
                dailyGoalMl = goal,
            )
            val total = ReminderPlanner.totalForDate(entries, today)
            // 延后触发前再核对：已达标或已过活动时段就不再打扰；
            // 喝水后静音不适用于延后（用户是明确要求稍后再提醒的）
            val nowMinute = now.toLocalDateTime(TimeZone.currentSystemDefault())
                .let { it.hour * 60 + it.minute }
            val snoozeBlocked = snooze && (
                nowMinute !in settings.activeStartMinutes until settings.activeEndMinutes ||
                    (settings.stopAtGoal && total >= goal)
                )
            if (shouldShow && !suppressed && !snoozeBlocked) {
                val remaining = (goal - total).coerceAtLeast(0)
                val message = if (total <= 0) {
                    "今天还没有喝水记录，先来一杯水吧"
                } else {
                    "今天已喝 $total ml，还差 $remaining ml 达成目标"
                }
                // 不再走系统通知：直接弹出录入页，提醒和记录一步完成
                DesktopReminderTray.requestReminder(message)
                if (!snooze) {
                    val mark = ReminderMark(
                        slotKey = lastSlotKey,
                        deviceId = myDeviceId,
                        shownAtEpochMs = nowMs,
                    )
                    repository.saveReminderMark(mark)
                    // 只发布提醒标记小文件，另一台设备触发时核对后跳过
                    if (config.enabled && config.isConfigured) {
                        runCatching { SyncEngine(repository).publishReminderMark(config, mark) }
                    }
                }
            }

            val nextTrigger = ReminderPlanner.nextTrigger(
                settings = settings,
                now = Clock.System.now(),
                entries = entries,
                dailyGoalMl = goal,
            )
            if (nextTrigger != null) {
                scheduleNext(nextTrigger)
            }
        } catch (_: Throwable) {
        }
    }
}

actual fun canScheduleExactReminders(): Boolean? =
    if (SystemTray.isSupported()) true else null

actual fun requestExactReminderPermission() = Unit

actual fun areRemindersNotificationsAllowed(): Boolean? =
    if (SystemTray.isSupported()) true else null

actual fun openReminderNotificationSettings() = Unit

@Composable
actual fun EnsureReminderNotificationPermission(enabled: Boolean) = Unit

actual fun checkReminderPermissions(): ReminderPermissionCheck {
    val traySupported = SystemTray.isSupported()
    return ReminderPermissionCheck(
        notificationsAllowed = traySupported,
        exactAlarmAllowed = traySupported,
        vibratorAvailable = null,
        channels = emptyList(),
    )
}

actual fun openReminderChannelSettings(): Boolean = false

actual fun openAutoStartSettings(): Boolean = false

actual fun reminderPermissionSettingsSupported(): Boolean = false

actual fun openBatteryOptimizationSettings() = Unit
