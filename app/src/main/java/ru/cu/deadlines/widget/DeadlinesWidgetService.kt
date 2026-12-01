package ru.cu.deadlines.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ru.cu.deadlines.R
import ru.cu.deadlines.model.ActivityWeight
import ru.cu.deadlines.model.DeepLink
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.WidgetLogic
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.SettingsStore
import java.time.Instant

/**
 * Список дедлайнов внутри виджета. ListView даёт прокрутку и столько строк,
 * сколько помещается в текущей высоте виджета.
 */
class DeadlinesWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return DeadlineRowsFactory(applicationContext, widgetId)
    }
}

private class DeadlineRowsFactory(
    private val context: Context,
    private val widgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    private val settings = SettingsStore(context)
    private val cache = CacheStore(context)
    private var rows: List<Entry> = emptyList()
    private var counts: Map<String, Int> = emptyMap()
    private var now: Instant = Instant.now()
    private var narrow = false

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        now = Instant.now()
        counts = settings.activityCounts
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        narrow = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250) < 250
        rows = cache.read()?.let { snapshot ->
            WidgetLogic.upcoming(snapshot.entries, now, Int.MAX_VALUE, settings.filters)
        } ?: emptyList()
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val entry = rows[position]
        val views = RemoteViews(context.packageName, R.layout.widget_row_deadline)
        val level = ActivityWeight.level(entry, now, counts)
        val color = severityColor(level)

        views.setTextViewText(R.id.title, entry.title)
        views.setTextViewText(R.id.left, WidgetLogic.humanRemaining(entry.deadline, now))
        views.setTextViewText(R.id.state, WidgetLogic.stateLabel(entry, now))
        views.setInt(R.id.strip, "setBackgroundColor", color)
        views.setTextViewText(
            R.id.sub,
            WidgetLogic.subtitle(entry) + " · " + ActivityWeight.label(entry, counts),
        )

        if (narrow) {
            views.setViewVisibility(R.id.sub, View.GONE)
            views.setViewVisibility(R.id.state, View.GONE)
        } else {
            views.setTextViewText(
                R.id.sub,
                WidgetLogic.subtitle(entry) + " · " + ActivityWeight.label(entry, counts),
            )
        }

        val fillIn = Intent().apply { data = Uri.parse(DeepLink.exercise(entry)) }
        views.setOnClickFillInIntent(R.id.row, fillIn)
        return views
    }

    private fun severityColor(level: Int): Int {
        val resource = when (level) {
            0 -> R.color.widget_severity_0
            1 -> R.color.widget_severity_1
            2 -> R.color.widget_severity_2
            3 -> R.color.widget_severity_3
            4 -> R.color.widget_severity_4
            else -> R.color.widget_severity_unknown
        }
        return context.getColor(resource)
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = rows[position].exerciseId.hashCode().toLong()

    override fun hasStableIds(): Boolean = false
}
