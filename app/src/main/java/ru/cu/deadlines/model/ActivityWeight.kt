package ru.cu.deadlines.model

import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.max

/**
 * Значимость работы. LMS отдаёт вес на весь тип активности, поэтому доля
 * одной работы считается как вес / число работ этого типа за семестр.
 * Число работ ввести автоматически нельзя — его задаёт человек в приложении.
 */
object ActivityWeight {

    const val UNSPECIFIED = "укажите кол-во"
    private const val SEP = "\u001F"

    fun key(courseId: String, kind: String): String =
        courseId + SEP + kind.trim().lowercase(Locale.ROOT)

    fun countFor(entry: Entry, counts: Map<String, Int>): Int? =
        counts[key(entry.courseId, entry.kind)]?.takeIf { it > 0 }

    /** Доля одной работы этого типа в итоговой оценке, 0..1. */
    fun share(entry: Entry, counts: Map<String, Int>): Double? {
        val weight = entry.weight ?: return null
        if (weight <= 0.0) return null
        val count = countFor(entry, counts) ?: return null
        return weight / count
    }

    fun label(entry: Entry, counts: Map<String, Int>): String {
        val share = share(entry, counts) ?: return "вес: $UNSPECIFIED"
        return "вес ${percentText(share)}"
    }

    /**
     * 0 — спокойно, 4 — горит; -1 — неизвестно (нет веса или счётчика).
     * Риск растёт с долей работы и падает со временем до дедлайна.
     */
    fun level(entry: Entry, now: Instant, counts: Map<String, Int>): Int {
        val deadline = entry.deadline ?: return -1
        if (entry.isOverdue(now)) return 4
        val share = share(entry, counts) ?: return -1
        val hours = Duration.between(now, deadline).toMinutes() / 60.0
        val days = max(hours / 24.0, 0.25)
        val risk = share * 100.0 / days
        return when {
            risk >= 4.0 -> 4
            risk >= 2.0 -> 3
            risk >= 1.0 -> 2
            risk >= 0.4 -> 1
            else -> 0
        }
    }

    fun percentText(share: Double): String {
        val pct = share * 100.0
        val text = if (pct >= 10.0) {
            String.format(Locale.US, "%.0f", pct)
        } else {
            String.format(Locale.US, "%.1f", pct)
        }
        return text.replace('.', ',') + " %"
    }
}
