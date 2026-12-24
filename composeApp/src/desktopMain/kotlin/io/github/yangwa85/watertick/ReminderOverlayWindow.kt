package io.github.yangwa85.watertick

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.rememberWindowState
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.data.DEFAULT_DAILY_GOAL_ML
import io.github.yangwa85.watertick.data.RecordPreferences
import io.github.yangwa85.watertick.data.toDrinkRecord
import io.github.yangwa85.watertick.reminder.ReminderAlarmScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/**
 * 桌面端全屏提醒窗口。独立置顶窗口保证提醒能盖住其它应用，
 * 内部数据与记录链路复用主 App 的 repository，点一下水量即写入同一份数据。
 */
@Composable
fun ReminderOverlayWindow(
    visible: Boolean,
    message: String,
    onDismiss: () -> Unit,
) {
    // 窗口只创建一次，用 visible 控制显隐：反复创建/销毁全屏透明窗口
    // 会让 Skiko 的显卡表面不断累积，长期驻留托盘时内存会涨到 1GB 上下。
    val repository = AppContainer.repository
    val entries by repository.entries.collectAsState(initial = emptyList())
    val dailyGoal by repository.dailyGoal.collectAsState(initial = DEFAULT_DAILY_GOAL_ML)
    val prefs by repository.recordPreferences.collectAsState(initial = RecordPreferences())
    val today = rememberToday()
    val todayTotal = remember(entries, today) {
        entries.map { it.toDrinkRecord(today) }
            .filter { it.dayOffset == 0 }
            .sumOf { it.amountMl }
    }

    val scope = rememberCoroutineScope()
    val appTheme = remember { AppTheme.fromId(ThemePreferences.readThemeId()) }
    val accentColor = remember { ThemePreferences.readAccentHex()?.let(::parseHexColor) }
    val darkMode = remember { AppDarkMode.fromId(ThemePreferences.readDarkMode()) }

    Window(
        onCloseRequest = onDismiss,
        visible = visible,
        transparent = true,
        undecorated = true,
        resizable = false,
        // 提醒必须盖在当前正在用的窗口之上，否则用户还得自己切过来
        alwaysOnTop = true,
        // Esc 直接跳过，不用去够那个「跳过」按钮
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                onDismiss()
                true
            } else {
                false
            }
        },
        // 最大化而非独占全屏：对齐参考图（任务栏仍可见），也避免盖住系统 UI
        state = rememberWindowState(placement = WindowPlacement.Maximized),
    ) {
        // AWT 层面再抢一次前台：alwaysOnTop 只保证 Z 序，toFront/requestFocus
        // 才让窗口拿到焦点（弹出瞬间就能直接点水量，不用先点一下窗口）
        val awtWindow = window
        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            awtWindow.isVisible = true
            awtWindow.isAlwaysOnTop = true
            awtWindow.toFront()
            awtWindow.requestFocus()
            // 主窗口有时会在 show 之后再抢一次焦点，隔一拍再拉一次更稳
            delay(120)
            awtWindow.toFront()
            awtWindow.requestFocus()
        }
        HeShuiTheme(theme = appTheme, accentColor = accentColor, darkMode = darkMode) {
            ReminderFullScreen(
                message = message,
                todayTotalMl = todayTotal,
                dailyGoalMl = dailyGoal,
                quickAmounts = prefs.quickAmounts,
                onRecord = { amount ->
                    val drink = prefs.lastDrinkName
                        ?.takeIf { name -> prefs.drinks.any { it.name == name } }
                        ?: prefs.drinks.firstOrNull { !it.hidden }?.name
                        ?: "白水"
                    scope.launch {
                        repository.rememberRecordChoice(drink, amount)
                        repository.addEntry(
                            amountMl = amount,
                            drinkType = drink,
                            occurredAt = Clock.System.now().toEpochMilliseconds(),
                        )
                        runCatching { io.github.yangwa85.watertick.sync.SyncEngine(repository).syncIfEnabled() }
                    }
                    onDismiss()
                },
                onSkip = onDismiss,
                onSnooze = { minutes ->
                    // 只顺延这一轮，下一轮常规提醒仍按原计划
                    ReminderAlarmScheduler.scheduleSnooze(
                        Clock.System.now().toEpochMilliseconds() + minutes * 60_000L,
                    )
                    onDismiss()
                },
            )
        }
    }
}
