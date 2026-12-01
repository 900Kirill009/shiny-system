package ru.cu.deadlines.storage

import android.content.Context
import ru.cu.deadlines.model.DeadlineFilters

/** Настройки вида: какие дедлайны показывать. Секретов здесь нет. */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var filters: DeadlineFilters
        get() = DeadlineFilters(
            overdueGraceDays = prefs.getInt(KEY_GRACE, DeadlineFilters.DEFAULT_GRACE_DAYS),
            horizonDays = prefs.getInt(KEY_HORIZON, DeadlineFilters.DEFAULT_HORIZON_DAYS),
            hideHandedIn = prefs.getBoolean(KEY_HIDE_HANDED, true),
            hideArchivedCourses = prefs.getBoolean(KEY_HIDE_ARCHIVED, true),
            hideForeignWork = prefs.getBoolean(KEY_HIDE_FOREIGN, true),
            hideAuditorium = prefs.getBoolean(KEY_HIDE_AUDITORIUM, true),
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_GRACE, value.overdueGraceDays)
                .putInt(KEY_HORIZON, value.horizonDays)
                .putBoolean(KEY_HIDE_HANDED, value.hideHandedIn)
                .putBoolean(KEY_HIDE_ARCHIVED, value.hideArchivedCourses)
                .putBoolean(KEY_HIDE_FOREIGN, value.hideForeignWork)
                .putBoolean(KEY_HIDE_AUDITORIUM, value.hideAuditorium)
                .apply()
        }

    /** Сколько работ каждого типа за семестр: ключ — ActivityWeight.key(курс, тип). */
    var activityCounts: Map<String, Int>
        get() {
            val raw = prefs.getString(KEY_COUNTS, null) ?: return emptyMap()
            return runCatching {
                val json = org.json.JSONObject(raw)
                buildMap {
                    json.keys().forEach { key ->
                        val count = json.optInt(key, 0)
                        if (count > 0) put(key, count)
                    }
                }
            }.getOrDefault(emptyMap())
        }
        set(value) {
            val json = org.json.JSONObject()
            value.filterValues { it > 0 }.forEach { (key, count) -> json.put(key, count) }
            prefs.edit().putString(KEY_COUNTS, json.toString()).apply()
        }

    companion object {
        private const val KEY_GRACE = "grace_days"
        private const val KEY_HORIZON = "horizon_days"
        private const val KEY_HIDE_HANDED = "hide_handed_in"
        private const val KEY_HIDE_ARCHIVED = "hide_archived"
        private const val KEY_HIDE_FOREIGN = "hide_foreign_work"
        private const val KEY_HIDE_AUDITORIUM = "hide_auditorium"
        private const val KEY_COUNTS = "activity_counts"
    }
}
