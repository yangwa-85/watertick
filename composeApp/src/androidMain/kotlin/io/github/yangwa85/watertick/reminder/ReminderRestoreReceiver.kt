package io.github.yangwa85.watertick.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.yangwa85.watertick.data.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = AppContainer.repository
                val settings = repository.reminderSettings.first()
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
}
