package io.github.yangwa85.watertick.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import io.github.yangwa85.watertick.MainActivity
import io.github.yangwa85.watertick.R
import io.github.yangwa85.watertick.data.AppContainer
import io.github.yangwa85.watertick.data.WaterEntryEntity
import io.github.yangwa85.watertick.reminder.ReminderPlanner
import io.github.yangwa85.watertick.reminder.ReminderSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt

/**
 * 四种小部件共用一份数据快照：今日总量、目标、百分比、下次提醒和最近记录。
 * App 内记录变化、主题变化、系统定时刷新都会走这里。
 */
object WaterWidgetUpdater {
    private const val REQUEST_OPEN = 5100
    private const val REQUEST_RECORD_BASE = 5300
    private const val MAX_ROWS = 4

    private val quickAmounts = listOf(100, 200, 300)

    /** 数据或配色变化后异步刷新所有已添加的小部件 */
    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { updateAll(appContext) }
        }
    }

    suspend fun updateAll(context: Context) {
        val snapshot = loadSnapshot()
        withContext(Dispatchers.Main) {
            WidgetKind.entries.forEach { kind -> push(context, kind, snapshot) }
        }
    }

    suspend fun updateKind(context: Context, kind: WidgetKind) {
        val snapshot = loadSnapshot()
        withContext(Dispatchers.Main) { push(context, kind, snapshot) }
    }


    private suspend fun loadSnapshot(): WidgetSnapshot {
        val repository = AppContainer.repository
        val entries = repository.entries.first()
        val goal = repository.dailyGoal.first()
        val settings = repository.reminderSettings.first()
        val zone = TimeZone.currentSystemDefault()
        val now = Clock.System.now()
        val today = now.toLocalDateTime(zone).date
        val total = ReminderPlanner.totalForDate(entries, today, zone)
        val percent = ((total * 100f) / goal.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
        val rows = entries
            .asSequence()
            .map { entry -> entry to occurredTime(entry, zone) }
            .filter { (_, time) -> time.date == today }
            .sortedByDescending { (entry, _) -> entry.occurredAt }
            .take(MAX_ROWS)
            .map { (entry, time) ->
                WidgetRow(
                    time = clock(time),
                    drink = entry.drinkType.ifBlank { "白水" },
                    amount = "${entry.amountMl} ml",
                )
            }
            .toList()

        return WidgetSnapshot(
            total = total,
            goal = goal,
            percent = percent,
            remaining = (goal - total).coerceAtLeast(0),
            reminder = reminderLabel(settings, now, entries, goal, today, zone),
            rows = rows,
            todayCount = entries.count { occurredTime(it, zone).date == today },
        )
    }

    private fun occurredTime(entry: WaterEntryEntity, zone: TimeZone): LocalDateTime =
        Instant.fromEpochMilliseconds(entry.occurredAt).toLocalDateTime(zone)

    private fun clock(time: LocalDateTime): String =
        "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"

    private fun reminderLabel(
        settings: ReminderSettings,
        now: Instant,
        entries: List<WaterEntryEntity>,
        goal: Int,
        today: kotlinx.datetime.LocalDate,
        zone: TimeZone,
    ): String {
        if (!settings.enabled || !settings.localEnabled) return "提醒未开启"
        val next = ReminderPlanner.nextTrigger(settings, now, entries, goal)
            ?: return "今天已无提醒"
        val time = Instant.fromEpochMilliseconds(next).toLocalDateTime(zone)
        val clock = clock(time)
        return if (time.date == today) "下次提醒 $clock" else "明天 $clock"
    }

    private fun push(context: Context, kind: WidgetKind, snapshot: WidgetSnapshot) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, kind.providerClass))
        if (ids.isEmpty()) return
        val colors = resolveWidgetColors(context)
        ids.forEach { id ->
            manager.updateAppWidget(id, buildViews(context, kind, snapshot, colors))
        }
    }

    private fun buildViews(
        context: Context,
        kind: WidgetKind,
        snapshot: WidgetSnapshot,
        colors: WidgetColors,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, kind.layoutId)
        val rootId = when (kind) {
            WidgetKind.RING -> R.id.widget_ring_root
            WidgetKind.OVERVIEW -> R.id.widget_root
            WidgetKind.RECORDS -> R.id.widget_records_root
            WidgetKind.QUICK -> R.id.widget_quick_root
        }
        views.setInt(rootId, "setBackgroundResource", colors.backgroundRes)
        views.setOnClickPendingIntent(rootId, openApp(context))

        when (kind) {
            WidgetKind.RING -> bindRing(views, snapshot, colors)
            WidgetKind.OVERVIEW -> bindOverview(context, views, snapshot, colors)
            WidgetKind.RECORDS -> bindRecords(views, snapshot, colors)
            WidgetKind.QUICK -> bindQuick(context, views, snapshot, colors)
        }
        return views
    }

    private fun bindRing(
        views: RemoteViews,
        snapshot: WidgetSnapshot,
        colors: WidgetColors,
    ) {
        views.setTextViewText(R.id.widget_ring_percent, "${snapshot.percent}%")
        views.setTextColor(R.id.widget_ring_percent, colors.accent)
        views.setTextViewText(
            R.id.widget_ring_total,
            "${snapshot.total.grouped()} / ${snapshot.goal.grouped()} ml",
        )
        views.setTextColor(R.id.widget_ring_total, colors.muted)
        views.setTextViewText(R.id.widget_ring_label, "今天")
        views.setTextColor(R.id.widget_ring_label, colors.muted)
        views.setTextViewText(
            R.id.widget_ring_remaining,
            if (snapshot.remaining > 0) "还差 ${snapshot.remaining.grouped()} ml" else "今日已达标",
        )
        views.setTextColor(R.id.widget_ring_remaining, colors.muted)
        views.setInt(R.id.widget_ring_icon, "setColorFilter", colors.accent)
        bindProgress(views, R.id.widget_ring_progress, snapshot.percent)
    }

    private fun bindOverview(
        context: Context,
        views: RemoteViews,
        snapshot: WidgetSnapshot,
        colors: WidgetColors,
    ) {
        views.setTextViewText(R.id.widget_title, "今天喝水")
        views.setTextColor(R.id.widget_title, colors.onSurface)
        views.setTextViewText(R.id.widget_reminder, snapshot.reminder)
        views.setTextColor(R.id.widget_reminder, colors.muted)
        views.setTextViewText(R.id.widget_percent, "${snapshot.percent}%")
        views.setTextColor(R.id.widget_percent, colors.accent)
        views.setTextViewText(
            R.id.widget_total,
            "${snapshot.total.grouped()} / ${snapshot.goal.grouped()} ml",
        )
        views.setTextColor(R.id.widget_total, colors.muted)
        bindProgress(views, R.id.widget_progress, snapshot.percent)
        bindQuickButtons(
            context,
            views,
            listOf(R.id.widget_quick_1, R.id.widget_quick_2, R.id.widget_quick_3),
            colors,
        )
    }

    private fun bindRecords(
        views: RemoteViews,
        snapshot: WidgetSnapshot,
        colors: WidgetColors,
    ) {
        views.setTextViewText(R.id.widget_records_title, "今日喝水")
        views.setTextColor(R.id.widget_records_title, colors.onSurface)
        views.setTextViewText(R.id.widget_records_percent, "${snapshot.percent}%")
        views.setTextColor(R.id.widget_records_percent, colors.accent)
        bindProgress(views, R.id.widget_records_progress, snapshot.percent)

        val rowIds = listOf(
            R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4,
        )
        val timeIds = listOf(
            R.id.widget_time_1, R.id.widget_time_2, R.id.widget_time_3, R.id.widget_time_4,
        )
        val drinkIds = listOf(
            R.id.widget_drink_1, R.id.widget_drink_2, R.id.widget_drink_3, R.id.widget_drink_4,
        )
        val amountIds = listOf(
            R.id.widget_amount_1, R.id.widget_amount_2, R.id.widget_amount_3, R.id.widget_amount_4,
        )

        rowIds.forEachIndexed { index, rowId ->
            val row = snapshot.rows.getOrNull(index)
            if (row == null) {
                views.setViewVisibility(rowId, View.GONE)
            } else {
                views.setViewVisibility(rowId, View.VISIBLE)
                views.setTextViewText(timeIds[index], row.time)
                views.setTextColor(timeIds[index], colors.muted)
                views.setTextViewText(drinkIds[index], row.drink)
                views.setTextColor(drinkIds[index], colors.onSurface)
                views.setTextViewText(amountIds[index], row.amount)
                views.setTextColor(amountIds[index], colors.onSurface)
            }
        }

        views.setViewVisibility(
            R.id.widget_records_empty,
            if (snapshot.rows.isEmpty()) View.VISIBLE else View.GONE,
        )
        views.setTextColor(R.id.widget_records_empty, colors.muted)
        views.setTextColor(R.id.widget_records_all, colors.accent)
    }

    private fun bindQuick(
        context: Context,
        views: RemoteViews,
        snapshot: WidgetSnapshot,
        colors: WidgetColors,
    ) {
        views.setTextViewText(R.id.widget_quick_total, "已喝 ${snapshot.total.grouped()} ml")
        views.setTextColor(R.id.widget_quick_total, colors.onSurface)
        views.setInt(R.id.widget_quick_icon, "setColorFilter", colors.accent)
        bindQuickButtons(
            context,
            views,
            listOf(R.id.widget_quick_1, R.id.widget_quick_2, R.id.widget_quick_3),
            colors,
            compact = true,
        )
    }

    private fun bindQuickButtons(
        context: Context,
        views: RemoteViews,
        ids: List<Int>,
        colors: WidgetColors,
        compact: Boolean = false,
    ) {
        ids.forEachIndexed { index, id ->
            val amount = quickAmounts.getOrNull(index) ?: return@forEachIndexed
            views.setTextViewText(id, if (compact) "+$amount" else "$amount ml")
            views.setTextColor(id, colors.accent)
            views.setInt(id, "setBackgroundResource", colors.chipRes)
            views.setOnClickPendingIntent(id, recordIntent(context, amount))
        }
    }

    /**
     * RemoteViews 没有进度条 tint 接口，进度条颜色由 widget_progress.xml 固定；
     * 数字、按钮和强调色仍然跟随主题变化。
     */
    private fun bindProgress(
        views: RemoteViews,
        viewId: Int,
        percent: Int,
    ) {
        views.setProgressBar(viewId, 100, percent, false)
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun recordIntent(context: Context, amount: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_RECORD_BASE + amount,
            Intent(context, WaterWidgetActionReceiver::class.java)
                .setAction(WaterWidgetActionReceiver.ACTION_RECORD)
                .putExtra(WaterWidgetActionReceiver.EXTRA_AMOUNT, amount),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun Int.grouped(): String =
        toString().reversed().chunked(3).joinToString(",").reversed()

    private data class WidgetSnapshot(
        val total: Int,
        val goal: Int,
        val percent: Int,
        val remaining: Int,
        val reminder: String,
        val rows: List<WidgetRow>,
        val todayCount: Int,
    )

    private data class WidgetRow(
        val time: String,
        val drink: String,
        val amount: String,
    )
}
