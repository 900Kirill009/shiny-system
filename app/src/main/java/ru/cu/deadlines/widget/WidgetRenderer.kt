package ru.cu.deadlines.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import ru.cu.deadlines.R
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.model.WidgetLogic
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.RefreshState
import java.time.Instant
import java.time.ZoneId

/** Рисует оба виджета из кэша. Сеть здесь не трогаем. */
object WidgetRenderer {

    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        DeadlinesWidgetProvider.ids(context, manager).forEach { renderDeadlines(context, manager, it) }
        StatusWidgetProvider.ids(context, manager).forEach { renderStatus(context, manager, it) }
    }

    fun renderDeadlines(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_deadlines)
        val cache = CacheStore(context)
        val snapshot = cache.read()
        val now = Instant.now()

        views.setTextViewText(
            R.id.updated,
            WidgetLogic.updatedLabel(snapshot?.fetchedAt, now, ZoneId.systemDefault())
        )
        views.removeAllViews(R.id.rows)

        val rows = snapshot?.let { WidgetLogic.upcoming(it.entries, now, rowsFor(context, manager, widgetId)) }
            ?: emptyList()

        if (rows.isEmpty()) {
            views.setViewVisibility(R.id.message, View.VISIBLE)
            views.setTextViewText(R.id.message, emptyMessage(context, cache))
        } else {
            views.setViewVisibility(R.id.message, View.GONE)
            rows.forEach { entry ->
                views.addView(R.id.rows, rowViews(context, entry, now))
            }
        }

        views.setOnClickPendingIntent(R.id.refresh, refreshPendingIntent(context))
        manager.updateAppWidget(widgetId, views)
    }

    fun renderStatus(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_status)
        val cache = CacheStore(context)
        val snapshot = cache.read()
        val now = Instant.now()

        views.setTextViewText(
            R.id.updated,
            WidgetLogic.updatedLabel(snapshot?.fetchedAt, now, ZoneId.systemDefault())
        )

        val counts = snapshot?.let { WidgetLogic.counts(it.entries, now) }
        views.setTextViewText(R.id.pending, (counts?.pending ?: 0).toString())
        views.setTextViewText(R.id.pending_label, "не начато")
        views.setTextViewText(R.id.in_progress, (counts?.inProgress ?: 0).toString())
        views.setTextViewText(R.id.in_progress_label, "в работе")
        views.setTextViewText(R.id.overdue, (counts?.overdue ?: 0).toString())
        views.setTextViewText(R.id.overdue_label, "просрочено")
        views.setTextViewText(R.id.on_review, (counts?.onReview ?: 0).toString())
        views.setTextViewText(R.id.on_review_label, "на проверке")

        val nearest = when {
            snapshot == null -> emptyMessage(context, cache)
            else -> WidgetLogic.nearestLabel(snapshot.entries, now)
        }
        views.setTextViewText(R.id.nearest, nearest)
        views.setOnClickPendingIntent(R.id.refresh, refreshPendingIntent(context))
        manager.updateAppWidget(widgetId, views)
    }

    private fun rowViews(context: Context, entry: Entry, now: Instant): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_row_deadline)
        row.setTextViewText(R.id.title, entry.title)
        row.setTextViewText(R.id.sub, WidgetLogic.subtitle(entry))
        row.setTextViewText(R.id.left, WidgetLogic.humanRemaining(entry.deadline, now))
        row.setTextViewText(R.id.state, WidgetLogic.stateLabel(entry, now))
        row.setOnClickPendingIntent(R.id.title, openPendingIntent(context, entry))
        return row
    }

    private fun emptyMessage(context: Context, cache: CacheStore): String = when (cache.state()) {
        RefreshState.SESSION_EXPIRED -> context.getString(R.string.widget_session_expired)
        RefreshState.NEVER -> context.getString(R.string.widget_empty)
        RefreshState.ERROR -> cache.lastError()?.let { "Ошибка: $it" }
            ?: context.getString(R.string.widget_empty)
        RefreshState.OK -> context.getString(R.string.widget_empty)
    }

    private fun rowsFor(context: Context, manager: AppWidgetManager, widgetId: Int): Int {
        val options = manager.getAppWidgetOptions(widgetId)
        val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        val fit = ((heightDp - 46) / 22).coerceIn(1, 6)
        return fit
    }

    private fun refreshPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DeadlinesWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        return PendingIntent.getBroadcast(
            context,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openPendingIntent(context: Context, entry: Entry): PendingIntent {
        val url = entry.url() ?: APP_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            entry.exerciseId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun Entry.url(): String? {
        if (courseId.isBlank()) return null
        return "$APP_URL/student/courses/$courseId"
    }

    const val ACTION_REFRESH = "ru.cu.deadlines.action.REFRESH"
    const val APP_URL = "https://my.centraluniversity.ru"
}
