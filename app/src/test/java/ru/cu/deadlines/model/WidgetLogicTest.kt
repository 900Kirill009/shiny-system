package ru.cu.deadlines.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetLogicTest {

    private val now: Instant = Instant.parse("2026-11-30T12:00:00Z")

    private fun entry(
        id: String,
        deadline: Instant?,
        status: TaskStatus = TaskStatus.UNKNOWN,
        title: String = "Работа $id",
    ) = Entry(
        exerciseId = id,
        courseId = "1",
        courseName = "Курс",
        longreadId = "2",
        longreadName = "Тема",
        title = title,
        kind = "Домашнее задание",
        deadline = deadline,
        maxScore = 10.0,
        status = status,
    )

    @Test
    fun `просроченное идёт первым, дальше по времени`() {
        val entries = listOf(
            entry("future-far", now.plus(Duration.ofDays(10))),
            entry("overdue", now.minus(Duration.ofDays(2))),
            entry("future-near", now.plus(Duration.ofHours(3))),
        )
        val order = WidgetLogic.upcoming(entries, now, 10).map { it.exerciseId }
        assertEquals(listOf("overdue", "future-near", "future-far"), order)
    }

    @Test
    fun `сданное вовремя не считается просроченным`() {
        val submitted = entry("a", now.minus(Duration.ofDays(1)), TaskStatus.SUBMITTED)
        assertFalse(submitted.isOverdue(now))
        val notStarted = entry("b", now.minus(Duration.ofDays(1)), TaskStatus.NOT_STARTED)
        assertTrue(notStarted.isOverdue(now))
    }

    @Test
    fun `счётчики разложены по статусам`() {
        val entries = listOf(
            entry("1", now.plus(Duration.ofDays(3)), TaskStatus.NOT_STARTED),
            entry("2", now.plus(Duration.ofDays(5)), TaskStatus.IN_PROGRESS),
            entry("3", now.plus(Duration.ofDays(5)), TaskStatus.ON_REVIEW),
            entry("4", now.plus(Duration.ofDays(5)), TaskStatus.EVALUATED),
            entry("5", now.minus(Duration.ofDays(1)), TaskStatus.IN_PROGRESS),
            entry("6", null, TaskStatus.NOT_STARTED),
        )
        val counts = WidgetLogic.counts(entries, now, DeadlineFilters(hideHandedIn = false, hideArchivedCourses = false))
        assertEquals(1, counts.pending)
        assertEquals(1, counts.inProgress)
        assertEquals(1, counts.overdue)
        assertEquals(1, counts.onReview)
        assertEquals(1, counts.evaluated)
    }

    @Test
    fun `русские склонения по правилу`() {
        // Правило: 1 → «час», 2..4 → «часа», 0 и 5..20 → «часов», 11..14 → «часов».
        val cases = listOf(1L, 2L, 3L, 4L, 5L, 11L, 12L, 21L, 22L, 25L, 101L, 111L)
        cases.forEach { n ->
            val mod100 = n % 100
            val mod10 = n % 10
            val word = when {
                mod100 in 11..14 -> "часов"
                mod10 == 1L -> "час"
                mod10 in 2..4 -> "часа"
                else -> "часов"
            }
            assertEquals("$n $word", WidgetLogic.plural(n, "час", "часа", "часов"))
        }
    }

    @Test
    fun `остаток времени читается по-человечески`() {
        assertEquals("3 дня", WidgetLogic.humanRemaining(now.plus(Duration.ofDays(3)), now))
        assertEquals("5 часов", WidgetLogic.humanRemaining(now.plus(Duration.ofHours(5)), now))
        assertEquals("12 мин", WidgetLogic.humanRemaining(now.plus(Duration.ofMinutes(12)), now))
        assertEquals(
            "просрочено 2 дня",
            WidgetLogic.humanRemaining(now.minus(Duration.ofDays(2)), now),
        )
        assertEquals("без дедлайна", WidgetLogic.humanRemaining(null, now))
    }

    @Test
    fun `оценка показывается как балл`() {
        val done = entry("a", now.minus(Duration.ofDays(1)), TaskStatus.EVALUATED).copy(score = 8.0)
        assertEquals("8/10", WidgetLogic.stateLabel(done, now))
        val overdue = entry("b", now.minus(Duration.ofDays(1)), TaskStatus.NOT_STARTED)
        assertEquals("просрочено", WidgetLogic.stateLabel(overdue, now))
    }

    @Test
    fun `пустой список не роняет виджет`() {
        assertTrue(WidgetLogic.upcoming(emptyList(), now, 5).isEmpty())
        assertEquals("ближайший дедлайн: нет", WidgetLogic.nearestLabel(emptyList(), now))
    }
}
