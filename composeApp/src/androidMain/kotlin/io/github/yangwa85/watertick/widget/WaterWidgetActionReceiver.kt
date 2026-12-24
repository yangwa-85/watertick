package io.github.yangwa85.watertick.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.reminder.ReminderAlarmScheduler
import io.github.yangwa85.watertick.sync.SyncEngine
import io.github.yangwa85.watertick.reminder.ReminderPlanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/** 小部件上的“一键记录”按钮：直接写库、重排下一次提醒、刷新所有小部件 */
class WaterWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val amount = resolveAmount(intent) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = AppContainer.repository
                val now = Clock.System.now()
                repository.addEntry(
                    amountMl = amount,
                    drinkType = "白水",
                    occurredAt = now.toEpochMilliseconds(),
                )
                // 后台快捷记录后尽力同步一次，失败不影响本地记录
                runCatching { SyncEngine(repository).syncIfEnabled() }
                val settings = repository.reminderSettings.first()
                val entries = repository.entries.first()
                val goal = repository.dailyGoal.first()
                ReminderAlarmScheduler.scheduleNext(
                    ReminderPlanner.nextTrigger(settings, now, entries, goal),
                )
                WaterWidgetUpdater.updateAll(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun resolveAmount(intent: Intent): Int? = when (intent.action) {
        ACTION_RECORD -> intent.getIntExtra(EXTRA_AMOUNT, 200).coerceIn(50, 2000)
        ACTION_RECORD_200 -> 200
        else -> null
    }

    companion object {
        const val ACTION_RECORD = "io.github.yangwa85.watertick.action.WIDGET_RECORD"
        const val EXTRA_AMOUNT = "io.github.yangwa85.watertick.extra.WIDGET_AMOUNT"

        /** 旧版小部件还在用的动作，保留兼容 */
        const val ACTION_RECORD_200 = "io.github.yangwa85.watertick.action.WIDGET_RECORD_200"
    }
}
