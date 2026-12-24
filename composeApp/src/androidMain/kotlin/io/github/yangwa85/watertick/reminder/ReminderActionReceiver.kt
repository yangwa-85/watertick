package io.github.yangwa85.watertick.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = AppContainer.repository
                val settings = repository.reminderSettings.first()

                suspend fun recordWater(amountMl: Int) {
                    val now = Clock.System.now().toEpochMilliseconds()
                    repository.addEntry(amountMl = amountMl, drinkType = "白水", occurredAt = now)
                    // 后台快捷记录后尽力同步一次，失败不影响本地记录
                    runCatching { SyncEngine(repository).syncIfEnabled() }
                    ReminderNotificationHelper.cancel(context)
                    // 已经喝了，取消可能还挂着的延后提醒
                    ReminderAlarmScheduler.cancelSnooze()
                    showToast(context, "已记录 $amountMl ml")
                }

                when (intent.action) {
                    ACTION_RECORD_AMOUNT -> {
                        val amount = intent.getIntExtra(EXTRA_AMOUNT_ML, 0)
                        if (amount !in 1..2000) {
                            showToast(context, "水量无效，请重试")
                            return@launch
                        }
                        recordWater(amount)
                    }
                    ACTION_SNOOZE -> {
                        val minutes = intent.getIntExtra(
                            EXTRA_SNOOZE_MINUTES,
                            settings.snoozeMinutes,
                        ).coerceIn(5, 60)
                        ReminderNotificationHelper.cancel(context)
                        // 只顺延这一轮，下一轮的常规提醒保持原计划
                        ReminderAlarmScheduler.scheduleSnooze(
                            Clock.System.now().toEpochMilliseconds() + minutes * 60_000L,
                        )
                        showToast(context, "已延后 $minutes 分钟")
                    }
                    else -> return@launch
                }

                val entries = repository.entries.first()
                val goal = repository.dailyGoal.first()
                ReminderAlarmScheduler.scheduleNext(
                    ReminderPlanner.nextTrigger(settings, Clock.System.now(), entries, goal),
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showToast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_RECORD_AMOUNT = "io.github.yangwa85.watertick.action.RECORD_AMOUNT"
        const val ACTION_SNOOZE = "io.github.yangwa85.watertick.action.SNOOZE_REMINDER"
        const val EXTRA_AMOUNT_ML = "io.github.yangwa85.watertick.extra.AMOUNT_ML"
        const val EXTRA_SNOOZE_MINUTES = "io.github.yangwa85.watertick.extra.SNOOZE_MINUTES"
    }
}
