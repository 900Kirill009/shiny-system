package ru.cu.deadlines.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ActivityWeightTest {

    private val now = Instant.parse("2026-12-01T12:00:00Z")

    private fun entry(weight: Double?, deadline: Instant? = now.plus(Duration.ofDays(5))) = Entry(
        exerciseId = "1",
        courseId = "1131",
        courseName = "Python",
        longreadId = "32756",
        longreadName = "Лонгрид",
        title = "Домашка 1",
        kind = "Домашнее задание",
        deadline = deadline,
        maxScore = 10.0,
        weight = weight,
    )

    @Test
    fun `доля работы — вес типа делить на число работ`() {
        val counts = mapOf(ActivityWeight.key("1131", "Домашнее задание") to 10)
        assertEquals(0.02, ActivityWeight.share(entry(0.2), counts)!!, 0.0001)
        assertEquals("вес 2,0 %", ActivityWeight.label(entry(0.2), counts))
    }

    @Test
    fun `без числа работ выводится заглушка`() {
        assertEquals("вес: укажите кол-во", ActivityWeight.label(entry(0.2), emptyMap()))
        assertEquals(-1, ActivityWeight.level(entry(0.2), now, emptyMap()))
    }

    @Test
    fun `вес ноль и отсутствие веса не дают значимости`() {
        val counts = mapOf(ActivityWeight.key("1131", "Домашнее задание") to 2)
        assertEquals(-1, ActivityWeight.level(entry(0.0), now, counts))
        assertEquals(-1, ActivityWeight.level(entry(null), now, counts))
    }

    @Test
    fun `чем ближе срок и больше вес, тем выше уровень`() {
        val counts = mapOf(ActivityWeight.key("1131", "Домашнее задание") to 1)
        val calm = ActivityWeight.level(entry(0.05, now.plus(Duration.ofDays(28))), now, counts)
        val medium = ActivityWeight.level(entry(0.2, now.plus(Duration.ofDays(20))), now, counts)
        val critical = ActivityWeight.level(entry(0.3, now.plus(Duration.ofDays(5))), now, counts)

        assertEquals(0, calm)
        assertEquals(2, medium)
        assertEquals(4, critical)
    }

    @Test
    fun `просроченная работа всегда критична`() {
        assertEquals(4, ActivityWeight.level(entry(0.2, now.minus(Duration.ofHours(1))), now, emptyMap()))
    }
}
