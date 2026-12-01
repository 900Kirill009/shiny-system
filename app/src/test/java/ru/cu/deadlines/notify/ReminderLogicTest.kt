package ru.cu.deadlines.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.TaskStatus
import java.time.Duration
import java.time.Instant

class ReminderLogicTest {

    private val now: Instant = Instant.parse("2026-11-30T12:00:00Z")

    private fun entry(
        id: String,
        inFuture: Duration?,
        status: TaskStatus = TaskStatus.NOT_STARTED,
    ) = Entry(
        exerciseId = id,
        courseId = "1",
        courseName = "Курс",
        longreadId = "2",
        longreadName = "Тема",
        title = "Работа $id",
        kind = "Домашнее задание",
        deadline = inFuture?.let { now.plus(it) },
        maxScore = 10.0,
        status = status,
    )

    @Test
    fun `за сутки приходит одно напоминание`() {
        val due = ReminderLogic.due(listOf(entry("a", Duration.ofHours(23))), now, emptySet())
        assertEquals(1, due.size)
        assertEquals("Дедлайн через сутки", due[0].title)
    }

    @Test
    fun `меньше трёх часов - напоминание за три часа, а не два сразу`() {
        val due = ReminderLogic.due(listOf(entry("a", Duration.ofHours(2))), now, emptySet())
        assertEquals(1, due.size)
        assertEquals("Дедлайн через 3 часа", due[0].title)
    }

    @Test
    fun `за 20 часов - только суточное`() {
        val due = ReminderLogic.due(listOf(entry("a", Duration.ofHours(20))), now, emptySet())
        assertEquals(1, due.size)
        assertEquals("Дедлайн через сутки", due[0].title)
    }

    @Test
    fun `за 30 часов напоминаний нет`() {
        assertTrue(ReminderLogic.due(listOf(entry("a", Duration.ofHours(30))), now, emptySet()).isEmpty())
    }

    @Test
    fun `повторно не напоминает`() {
        val one = entry("a", Duration.ofHours(1))
        val first = ReminderLogic.due(listOf(one), now, emptySet())
        assertEquals(1, first.size)
        val second = ReminderLogic.due(listOf(one), now, setOf(first[0].key))
        assertTrue(second.isEmpty())
    }

    @Test
    fun `сданное и просроченное не напоминаем`() {
        val submitted = entry("a", Duration.ofHours(1), TaskStatus.SUBMITTED)
        val overdue = entry("b", Duration.ofHours(-1))
        assertTrue(ReminderLogic.due(listOf(submitted, overdue), now, emptySet()).isEmpty())
    }

    @Test
    fun `ключ дедупликации привязан к дедлайну`() {
        val a = entry("a", Duration.ofHours(2))
        val later = entry("a", Duration.ofHours(20))
        assertEquals(
            ReminderLogic.key(a, a.deadline!!, Duration.ofHours(24)),
            ReminderLogic.key(a, a.deadline!!, Duration.ofHours(24)),
        )
        assertTrue(
            ReminderLogic.key(a, a.deadline!!, Duration.ofHours(24)) !=
                ReminderLogic.key(later, later.deadline!!, Duration.ofHours(24))
        )
    }
}
