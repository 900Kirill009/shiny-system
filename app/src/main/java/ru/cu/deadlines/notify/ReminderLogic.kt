package ru.cu.deadlines.notify

import ru.cu.deadlines.model.DeadlineFilters
import ru.cu.deadlines.model.DeepLink
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.WidgetLogic
import java.time.Duration
import java.time.Instant

data class Reminder(
    val key: String,
    val title: String,
    val text: String,
    val link: String? = null,
)

/**
 * Решение «пора напомнить?» без единой строчки Android.
 * Пороги: за сутки и за три часа до дедлайна. Если подошли оба сразу —
 * отправляется только один, самый близкий.
 */
object ReminderLogic {

    val THRESHOLDS: List<Duration> = listOf(Duration.ofHours(24), Duration.ofHours(3))

    fun due(
        entries: List<Entry>,
        now: Instant,
        alreadySent: Set<String>,
        filters: DeadlineFilters = DeadlineFilters.DEFAULT,
    ): List<Reminder> {
        val result = mutableListOf<Reminder>()
        for (entry in entries) {
            val deadline = entry.deadline ?: continue
            if (!deadline.isAfter(now)) continue
            if (entry.status.isHandedIn) continue
            if (!filters.allows(entry, now)) continue

            val remaining = Duration.between(now, deadline)
            val threshold = THRESHOLDS.filter { remaining <= it }.minOrNull() ?: continue
            val key = key(entry, deadline, threshold)
            if (key in alreadySent) continue

            result += Reminder(
                key = key,
                title = "Дедлайн ${label(threshold)}",
                text = "${entry.title} · ${entry.courseName}\n" +
                    "Сдать ${WidgetLogic.humanRemaining(deadline, now)}",
                link = DeepLink.exercise(entry),
            )
        }
        return result
    }

    fun key(entry: Entry, deadline: Instant, threshold: Duration): String =
        "${entry.exerciseId}|$deadline|${threshold.toHours()}h"

    fun label(threshold: Duration): String = when (threshold.toHours()) {
        24L -> "через сутки"
        3L -> "через 3 часа"
        else -> "скоро"
    }

    fun atLabel(threshold: Duration): String = when (threshold.toHours()) {
        24L -> "за сутки"
        3L -> "за 3 часа"
        else -> "скоро"
    }
}
