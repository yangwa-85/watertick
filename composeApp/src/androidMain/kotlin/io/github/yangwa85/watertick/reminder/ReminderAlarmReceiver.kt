package io.github.yangwa85.watertick.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.sync.SyncEngine
import io.github.yangwa85.watertick.sync.SyncPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TRIGGER) return

        val slotKey = intent.getLongExtra(EXTRA_SLOT_KEY, 0L)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = AppContainer.repository
                val settings = repository.reminderSettings.first()
                val entries = repository.entries.first()
                val goal = repository.dailyGoal.first()
                val now = Clock.System.now()
                val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
                val nowMs = now.toEpochMilliseconds()
                val myDeviceId = SyncPreferences.readDeviceId()

                // 延后提醒：用户主动要求稍后再提醒。跳过错峰与跨设备去重，
                // 只核对是否已完成目标/刚喝过，避免顺延后仍然打扰。
                if (intent.getBooleanExtra(EXTRA_SNOOZE, false)) {
                    val nowMinute = now.toLocalDateTime(TimeZone.currentSystemDefault())
                        .let { it.hour * 60 + it.minute }
                    val withinActiveWindow = nowMinute in
                        settings.activeStartMinutes until settings.activeEndMinutes
                    if (settings.enabled && settings.localEnabled && withinActiveWindow) {
                        val total = ReminderPlanner.totalForDate(entries, today)
                        val goalReached = settings.stopAtGoal && total >= goal
                        val shouldShow = ReminderPlanner.shouldShowProgressReminder(
                            settings = settings,
                            at = now,
                            entries = entries,
                            dailyGoalMl = goal,
                        )
                        // 延后是用户明确要求的，不再套用“喝水后静音”；只有达标才跳过
                        if (!goalReached && shouldShow) {
                            runCatching {
                                ReminderNotificationHelper.showReminder(
                                    context = context,
                                    settings = settings,
                                    totalMl = total,
                                    goalMl = goal,
                                )
                            }
                        }
                    }
                    // 下一轮正常提醒在首次弹窗时已经排好，这里不重排也不写标记
                    return@launch
                }

                val plannedTrigger = if (slotKey > 0L) {
                    slotKey
                } else {
                    ReminderPlanner.nextTrigger(settings, now, entries, goal) ?: 0L
                }

                // 错峰：从设备晚 25 秒再核对一次，给主设备留出上传标记的时间
                val priority = ReminderPriority.fromStorage(SyncPreferences.readReminderPriority())
                val alreadyDelayed = intent.getBooleanExtra(EXTRA_DELAYED, false)
                if (settings.enabled && settings.localEnabled &&
                    !alreadyDelayed && !ReminderPriorityPolicy.isPrimary(priority)
                ) {
                    ReminderAlarmScheduler.scheduleDelayedCheck(
                        triggerAtEpochMillis = nowMs + ReminderPriorityPolicy.SECONDARY_DELAY_MS,
                        slotKey = plannedTrigger,
                    )
                    // 同时把下一轮排上，避免延迟核对那次闹钟被系统丢掉后整条提醒链中断
                    ReminderAlarmScheduler.scheduleNext(
                        ReminderPlanner.nextTrigger(settings, now, entries, goal),
                    )
                    Log.d(TAG, "defer: ${ReminderPriorityPolicy.SECONDARY_DELAY_MS}ms for primary device")
                    return@launch
                }

                // 跨设备去重：本轮提醒已由其他设备弹出时本机跳过。
                // 只允许一次短超时（约 5 秒）的查询，超时立即回退为正常提醒。
                var suppressed = false
                val config = SyncPreferences.readConfig()
                if (config.enabled && config.isConfigured) {
                    val localMark = repository.reminderMark()
                    if (ReminderDedup.shouldSuppress(myDeviceId, plannedTrigger, localMark, nowMs)) {
                        suppressed = true
                        Log.d(TAG, "skip: marked by ${localMark?.deviceId}")
                    } else {
                        val remoteMark = SyncEngine(repository).fetchRemoteMark(config)
                        if (ReminderDedup.shouldSuppress(myDeviceId, plannedTrigger, remoteMark, nowMs)) {
                            suppressed = true
                            Log.d(TAG, "skip: remote mark from ${remoteMark?.deviceId}")
                        }
                    }
                }

                if (settings.enabled && settings.localEnabled && !suppressed) {
                    val shouldShow = ReminderPlanner.shouldShowProgressReminder(
                        settings = settings,
                        at = now,
                        entries = entries,
                        dailyGoalMl = goal,
                    )
                    if (shouldShow) {
                        val total = ReminderPlanner.totalForDate(entries, today)
                        runCatching {
                            ReminderNotificationHelper.showReminder(
                                context = context,
                                settings = settings,
                                totalMl = total,
                                goalMl = goal,
                            )
                        }
                        val mark = ReminderMark(
                            slotKey = plannedTrigger,
                            deviceId = myDeviceId,
                            shownAtEpochMs = nowMs,
                        )
                        repository.saveReminderMark(mark)
                        // 只上传提醒标记小文件，不在这里做全量同步，避免后台超时与流量浪费
                        if (config.enabled && config.isConfigured) {
                            runCatching { SyncEngine(repository).publishReminderMark(config, mark) }
                        }
                    }
                }

                // 用（可能已合并）最新数据重排下一次提醒
                val latestSettings = repository.reminderSettings.first()
                val latestEntries = repository.entries.first()
                val latestGoal = repository.dailyGoal.first()
                ReminderAlarmScheduler.scheduleNext(
                    ReminderPlanner.nextTrigger(
                        settings = latestSettings,
                        now = Clock.System.now(),
                        entries = latestEntries,
                        dailyGoalMl = latestGoal,
                    ),
                )
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER = "io.github.yangwa85.watertick.action.REMINDER_TRIGGER"
        const val EXTRA_SLOT_KEY = "slot_key"
        const val EXTRA_DELAYED = "delayed"
        const val EXTRA_SNOOZE = "snooze"
        private const val TAG = "ReminderDedup"
    }
}
