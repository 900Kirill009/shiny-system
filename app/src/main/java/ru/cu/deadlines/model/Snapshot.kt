package ru.cu.deadlines.model

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Снимок данных с сервера: всё, что показывают виджеты. */
data class Snapshot(
    val fetchedAt: Instant,
    val entries: List<Entry>,
    val longreads: Map<String, CachedLongread> = emptyMap(),
)

data class Entry(
    val exerciseId: String,
    val courseId: String,
    val courseName: String,
    val longreadId: String,
    val longreadName: String,
    val title: String,
    val kind: String,
    val deadline: Instant?,
    val maxScore: Double?,
    val weight: Double? = null,
    val taskId: String? = null,
    val status: TaskStatus = TaskStatus.UNKNOWN,
    val score: Double? = null,
    val lateDays: Int? = null,
    val themeId: String? = null,
    val archived: Boolean = false,
    /** Почему статус не получен: обычно работа другой группы или её нет в материалах. */
    val statusError: String? = null,
) {
    fun isOverdue(now: Instant): Boolean {
        val d = deadline ?: return false
        return d.isBefore(now) && !status.isHandedIn
    }

    fun isDone(now: Instant): Boolean = status.isHandedIn
}

/** Работа из дерева курса → запись снимка (статус пока неизвестен). */
fun ExerciseRef.toEntry(): Entry = Entry(
    exerciseId = exerciseId,
    courseId = courseId,
    courseName = courseName,
    longreadId = longreadId,
    longreadName = longreadName,
    title = title,
    kind = kind,
    deadline = deadline,
    maxScore = maxScore,
    weight = weight,
    themeId = themeId,
    archived = courseArchived,
)

/** Кэш материалов лонгрида: имя работы → taskId. */
data class CachedLongread(
    val fetchedAt: Instant,
    val tasksByName: Map<String, String>,
)

data class Counts(
    val pending: Int,
    val inProgress: Int,
    val overdue: Int,
    val onReview: Int,
    val evaluated: Int,
)

object WidgetLogic {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    /** Порядок в виджете: сначала просроченное, потом ближайшее по времени. */
    fun upcoming(
        entries: List<Entry>,
        now: Instant,
        limit: Int,
        filters: DeadlineFilters = DeadlineFilters.DEFAULT,
    ): List<Entry> =
        filters.apply(entries, now)
            .sortedWith(
                compareByDescending<Entry> { it.isOverdue(now) }
                    .thenBy { it.deadline }
            )
            .take(limit)

    fun counts(
        entries: List<Entry>,
        now: Instant,
        filters: DeadlineFilters = DeadlineFilters.DEFAULT,
    ): Counts {
        val live = filters.apply(entries, now)
        return Counts(
            pending = live.count { (it.status == TaskStatus.NOT_STARTED || it.status == TaskStatus.UNKNOWN) && !it.isOverdue(now) },
            inProgress = live.count { it.status == TaskStatus.IN_PROGRESS && !it.isOverdue(now) },
            overdue = live.count { it.isOverdue(now) },
            onReview = live.count { it.status == TaskStatus.ON_REVIEW || it.status == TaskStatus.SUBMITTED },
            evaluated = live.count { it.status == TaskStatus.EVALUATED },
        )
    }

    /** «3 дня», «5 часов», «12 минут», «просрочено 2 дня». */
    fun humanRemaining(deadline: Instant?, now: Instant): String {
        if (deadline == null) return "без дедлайна"
        val overdue = deadline.isBefore(now)
        val d = if (overdue) Duration.between(deadline, now) else Duration.between(now, deadline)
        val text = when {
            d.toMinutes() < 1 -> "меньше минуты"
            d.toHours() < 1 -> "${d.toMinutes()} мин"
            d.toDays() < 1 -> plural(d.toHours(), "час", "часа", "часов")
            else -> plural(d.toDays(), "день", "дня", "дней")
        }
        return if (overdue) "просрочено $text" else text
    }

    fun plural(n: Long, one: String, few: String, many: String): String {
        val mod100 = n % 100
        val mod10 = n % 10
        val word = when {
            mod100 in 11..14 -> many
            mod10 == 1L -> one
            mod10 in 2..4 -> few
            else -> many
        }
        return "$n $word"
    }

    fun updatedLabel(fetchedAt: Instant?, now: Instant, zone: ZoneId): String {
        if (fetchedAt == null) return "ещё не обновлялось"
        val then = ZonedDateTime.ofInstant(fetchedAt, zone)
        val minutes = Duration.between(fetchedAt, now).toMinutes()
        val age = when {
            minutes < 1 -> "только что"
            minutes < 60 -> "${minutes} мин назад"
            minutes < 60 * 24 -> plural(minutes / 60, "час", "часа", "часов") + " назад"
            else -> plural(minutes / (60 * 24), "день", "дня", "дней") + " назад"
        }
        return "обновлено ${then.format(timeFmt)} · $age"
    }

    fun nearestLabel(
        entries: List<Entry>,
        now: Instant,
        filters: DeadlineFilters = DeadlineFilters.DEFAULT,
    ): String {
        val next = filters.apply(entries, now).filter { it.deadline != null && it.deadline.isAfter(now) }
            .minByOrNull { it.deadline!! } ?: return "ближайший дедлайн: нет"
        val d = next.deadline!!
        val day = DateTimeFormatter.ofPattern("d MMM").withZone(ZoneId.systemDefault()).format(d)
        val time = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(d)
        return "ближайший: $day $time · ${humanRemaining(d, now)}"
    }

    fun subtitle(entry: Entry): String = listOf(entry.courseName, entry.kind)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

    fun stateLabel(entry: Entry, now: Instant): String = when {
        entry.isOverdue(now) -> "просрочено"
        entry.status == TaskStatus.EVALUATED && entry.score != null ->
            "${trimNumber(entry.score)}${entry.maxScore?.let { "/" + trimNumber(it) } ?: ""}"
        else -> entry.status.label
    }

    fun trimNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString()
        else String.format(java.util.Locale.US, "%.1f", value)
}
