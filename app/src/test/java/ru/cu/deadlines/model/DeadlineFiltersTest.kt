package ru.cu.deadlines.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class DeadlineFiltersTest {

    private val now = Instant.parse("2026-12-01T12:00:00Z")

    private fun entry(
        id: String,
        deadline: Instant?,
        status: TaskStatus = TaskStatus.NOT_STARTED,
        archived: Boolean = false,
    ) = Entry(
        exerciseId = id,
        courseId = "1131",
        courseName = "Python",
        longreadId = "32756",
        longreadName = "Лонгрид",
        title = "Работа $id",
        kind = "Домашнее задание",
        deadline = deadline,
        maxScore = 10.0,
        status = status,
        themeId = "10085",
        archived = archived,
    )

    @Test
    fun `просрочка больше семи суток скрыта по умолчанию`() {
        val fresh = entry("1", now.minus(Duration.ofDays(3)))
        val stale = entry("2", now.minus(Duration.ofDays(8)))
        val visible = DeadlineFilters.DEFAULT.apply(listOf(fresh, stale), now)
        assertEquals(listOf("1"), visible.map { it.exerciseId })
    }

    @Test
    fun `без ограничения по просрочке старые работы видны`() {
        val stale = entry("2", now.minus(Duration.ofDays(90)))
        val filters = DeadlineFilters(overdueGraceDays = DeadlineFilters.UNLIMITED)
        assertTrue(filters.allows(stale, now))
    }

    @Test
    fun `далёкое будущее отсекается горизонтом`() {
        val soon = entry("1", now.plus(Duration.ofDays(5)))
        val far = entry("2", now.plus(Duration.ofDays(40)))
        val filters = DeadlineFilters(horizonDays = 30)
        assertEquals(listOf("1"), filters.apply(listOf(soon, far), now).map { it.exerciseId })
        val all = DeadlineFilters(horizonDays = 0)
        assertEquals(2, all.apply(listOf(soon, far), now).size)
    }

    @Test
    fun `сданное и архивное скрываются переключателями`() {
        val done = entry("1", now.plus(Duration.ofDays(2)), TaskStatus.EVALUATED)
        val archived = entry("2", now.plus(Duration.ofDays(2)), archived = true)
        assertTrue(DeadlineFilters.DEFAULT.apply(listOf(done, archived), now).isEmpty())
        val showAll = DeadlineFilters(hideHandedIn = false, hideArchivedCourses = false)
        assertEquals(2, showAll.apply(listOf(done, archived), now).size)
    }

    @Test
    fun `работа без дедлайна не попадает в подборку`() {
        assertFalse(DeadlineFilters.DEFAULT.allows(entry("1", null), now))
    }

    @Test
    fun `работа другой группы скрыта, но возвращается переключателем`() {
        val own = entry("1", now.plus(Duration.ofDays(3)))
        val foreign = entry("2", now.plus(Duration.ofDays(3)))
            .copy(statusError = "задание другой группы")

        assertEquals(listOf("1"), DeadlineFilters.DEFAULT.apply(listOf(own, foreign), now).map { it.exerciseId })

        val showForeign = DeadlineFilters(hideForeignWork = false)
        assertEquals(listOf("1", "2"), showForeign.apply(listOf(own, foreign), now).map { it.exerciseId })
    }

    @Test
    fun `квизы и семинары скрыты, но возвращаются переключателем`() {
        val quiz = entry("1", now.plus(Duration.ofDays(2))).copy(kind = "Квиз")
        val seminar = entry("2", now.plus(Duration.ofDays(2))).copy(title = "Seminar 21. Week 11")
        val seminarKind = entry("3", now.plus(Duration.ofDays(2))).copy(kind = "Аудиторная работа на семинарах")
        val homework = entry("4", now.plus(Duration.ofDays(2)))

        val all = listOf(quiz, seminar, seminarKind, homework)
        assertEquals(listOf("4"), DeadlineFilters.DEFAULT.apply(all, now).map { it.exerciseId })

        val showAuditorium = DeadlineFilters(hideAuditorium = false)
        assertEquals(4, showAuditorium.apply(all, now).size)
    }
}

class DeepLinkTest {

    private fun entry(themeId: String?) = Entry(
        exerciseId = "48139",
        courseId = "1131",
        courseName = "Python",
        longreadId = "32756",
        longreadName = "Лонгрид",
        title = "Работа",
        kind = "Домашнее задание",
        deadline = null,
        maxScore = 10.0,
        themeId = themeId,
    )

    @Test
    fun `ссылка ведёт на страницу работы`() {
        assertEquals(
            "https://my.centraluniversity.ru/learn/courses/view/actual/1131/themes/10085/longreads/32756",
            DeepLink.exercise(entry("10085")),
        )
    }

    @Test
    fun `без темы остаётся страница курса`() {
        assertEquals(
            "https://my.centraluniversity.ru/learn/courses/view/actual/1131",
            DeepLink.exercise(entry(null)),
        )
    }

    @Test
    fun `тема читается из overview и попадает в запись`() {
        val body = JSONObject(
            """
            {
              "themes": [
                {
                  "id": 10085,
                  "longreads": [
                    {
                      "id": 32756,
                      "name": "Домашка по Python",
                      "exercises": [
                        { "id": 777, "name": "Задача", "deadline": "2026-12-05T23:59:00+03:00" }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val entry = LmsParse.exercises(body, "1131", "Python", courseArchived = true).single().toEntry()
        assertEquals("10085", entry.themeId)
        assertTrue(entry.archived)
        assertEquals(
            "https://my.centraluniversity.ru/learn/courses/view/actual/1131/themes/10085/longreads/32756",
            DeepLink.exercise(entry),
        )
    }
}
