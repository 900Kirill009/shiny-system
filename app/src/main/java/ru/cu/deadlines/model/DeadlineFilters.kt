package ru.cu.deadlines.model

import java.time.Duration
import java.time.Instant

/**
 * Какие дедлайны вообще стоит показывать. Всё, что отфильтровано,
 * не попадает ни в виджеты, ни в список, ни в напоминания.
 */
data class DeadlineFilters(
    /** Сколько суток просрочка ещё считается: 0 — не показывать просроченное, -1 — без ограничения. */
    val overdueGraceDays: Int = DEFAULT_GRACE_DAYS,
    /** Горизонт вперёд в сутках: 0 — без ограничения. */
    val horizonDays: Int = DEFAULT_HORIZON_DAYS,
    /** Сданные и оценённые работы не занимают место в списке. */
    val hideHandedIn: Boolean = true,
    /** Работы архивных курсов скрыты. */
    val hideArchivedCourses: Boolean = true,
    /** Работы с ошибкой статуса — обычно задания других групп или другого преподавателя. */
    val hideForeignWork: Boolean = true,
    /** Квизы, семинары и прочая аудиторная работа по умолчанию не нужна. */
    val hideAuditorium: Boolean = true,
) {
    fun allows(entry: Entry, now: Instant): Boolean {
        val deadline = entry.deadline ?: return false
        if (hideHandedIn && entry.status.isHandedIn) return false
        if (hideArchivedCourses && entry.archived) return false
        if (hideForeignWork && entry.statusError != null) return false
        if (hideAuditorium && isAuditorium(entry)) return false
        if (overdueGraceDays >= 0 && deadline.isBefore(now)) {
            val overdue = Duration.between(deadline, now)
            if (overdue > Duration.ofDays(overdueGraceDays.toLong())) return false
        }
        if (horizonDays > 0) {
            val ahead = Duration.between(now, deadline)
            if (ahead > Duration.ofDays(horizonDays.toLong())) return false
        }
        return true
    }

    fun apply(entries: List<Entry>, now: Instant): List<Entry> = entries.filter { allows(it, now) }

    companion object {
        const val DEFAULT_GRACE_DAYS = 7
        const val DEFAULT_HORIZON_DAYS = 30
        const val UNLIMITED = -1
        val DEFAULT = DeadlineFilters()

        /** Аудиторная работа: квизы, семинары, задания на парах. */
        private val AUDITORIUM = Regex("(?iu)квиз|quiz|seminar|семинар|аудиторн")

        fun isAuditorium(entry: Entry): Boolean =
            AUDITORIUM.containsMatchIn(entry.kind) || AUDITORIUM.containsMatchIn(entry.title)
    }
}
