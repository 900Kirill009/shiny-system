package ru.cu.deadlines.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import ru.cu.deadlines.R
import ru.cu.deadlines.model.DeadlineFilters
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.model.WidgetLogic
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.RefreshState
import ru.cu.deadlines.storage.SettingsStore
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
        val filters = SettingsStore(context).filters

        views.setTextViewText(
            R.id.updated,
            WidgetLogic.updatedLabel(snapshot?.fetchedAt, now, ZoneId.systemDefault())
        )

        val rows = snapshot?.let {
            WidgetLogic.upcoming(it.entries, now, Int.MAX_VALUE, filters)
        } ?: emptyList()

        if (rows.isEmpty()) {
            views.setViewVisibility(R.id.list, View.GONE)
            views.setViewVisibility(R.id.message, View.VISIBLE)
            views.setTextViewText(R.id.message, emptyMessage(context, cache, snapshot, now, filters))
        } else {
            views.setViewVisibility(R.id.list, View.VISIBLE)
            views.setViewVisibility(R.id.message, View.GONE)
        }

        val adapter = Intent(context, DeadlinesWidgetService::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            data = Uri.parse("cu-deadlines://widget/$widgetId")
        }
        views.setRemoteAdapter(R.id.list, adapter)
        views.setPendingIntentTemplate(R.id.list, openTemplatePendingIntent(context))
        views.setOnClickPendingIntent(R.id.refresh, refreshPendingIntent(context))

        manager.updateAppWidget(widgetId, views)
        manager.notifyAppWidgetViewDataChanged(widgetId, R.id.list)
    }

    fun renderStatus(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_status)
        val cache = CacheStore(context)
        val snapshot = cache.read()
        val now = Instant.now()
        val filters = SettingsStore(context).filters

        views.setTextViewText(
            R.id.updated,
            WidgetLogic.updatedLabel(snapshot?.fetchedAt, now, ZoneId.systemDefault())
        )

        val counts = snapshot?.let { WidgetLogic.counts(it.entries, now, filters) }
        views.setTextViewText(R.id.pending, (counts?.pending ?: 0).toString())
        views.setTextViewText(R.id.pending_label, "не начато")
        views.setTextViewText(R.id.in_progress, (counts?.inProgress ?: 0).toString())
        views.setTextViewText(R.id.in_progress_label, "в работе")
        views.setTextViewText(R.id.overdue, (counts?.overdue ?: 0).toString())
        views.setTextViewText(R.id.overdue_label, "просрочено")
        views.setTextViewText(R.id.on_review, (counts?.onReview ?: 0).toString())
        views.setTextViewText(R.id.on_review_label, "на проверке")

        val nearest = when {
            snapshot == null -> emptyMessage(context, cache, null, now, filters)
            else -> WidgetLogic.nearestLabel(snapshot.entries, now, filters)
        }
        views.setTextViewText(R.id.nearest, nearest)
        views.setOnClickPendingIntent(R.id.refresh, refreshPendingIntent(context))
        manager.updateAppWidget(widgetId, views)
    }

    private fun emptyMessage(
        context: Context,
        cache: CacheStore,
        snapshot: Snapshot?,
        now: Instant,
        filters: DeadlineFilters,
    ): String {
        val state = cache.state()
        if (snapshot != null && state == RefreshState.OK) {
            val all = snapshot.entries.count { it.deadline != null }
            if (all > 0 && filters.apply(snapshot.entries, now).isEmpty()) {
                return "Под фильтры ничего не подходит: работ $all. Настройте фильтры в приложении."
            }
        }
        return when (state) {
            RefreshState.SESSION_EXPIRED -> context.getString(R.string.widget_session_expired)
            RefreshState.NEVER -> context.getString(R.string.widget_empty)
            RefreshState.ERROR -> cache.lastError()?.let { "Ошибка: $it" }
                ?: context.getString(R.string.widget_empty)
            RefreshState.OK -> context.getString(R.string.widget_empty)
        }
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

    /**
     * Шаблон клика по строке: строки подставляют свой адрес через fill-in intent,
     * поэтому одно PendingIntent открывает разные страницы работ.
     */
    private fun openTemplatePendingIntent(context: Context): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://my.centraluniversity.ru/learn")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            42,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    const val ACTION_REFRESH = "ru.cu.deadlines.action.REFRESH"
}
