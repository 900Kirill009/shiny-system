package ru.cu.deadlines.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import ru.cu.deadlines.work.RefreshScheduler

class DeadlinesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetRenderer.renderDeadlines(context, manager, it) }
        RefreshScheduler.requestImmediate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetRenderer.ACTION_REFRESH) {
            RefreshScheduler.requestImmediate(context)
            WidgetRenderer.renderAll(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        WidgetRenderer.renderDeadlines(context, manager, appWidgetId)
    }

    companion object {
        fun ids(context: Context, manager: AppWidgetManager): IntArray =
            manager.getAppWidgetIds(android.content.ComponentName(context, DeadlinesWidgetProvider::class.java))
    }
}

class StatusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetRenderer.renderStatus(context, manager, it) }
        RefreshScheduler.requestImmediate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetRenderer.ACTION_REFRESH) {
            RefreshScheduler.requestImmediate(context)
            WidgetRenderer.renderAll(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        WidgetRenderer.renderStatus(context, manager, appWidgetId)
    }

    companion object {
        fun ids(context: Context, manager: AppWidgetManager): IntArray =
            manager.getAppWidgetIds(android.content.ComponentName(context, StatusWidgetProvider::class.java))
    }
}
