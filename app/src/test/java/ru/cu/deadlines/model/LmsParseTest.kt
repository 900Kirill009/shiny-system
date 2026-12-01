package ru.cu.deadlines.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Фикстуры повторяют структуру ответов из spec/lmsapi.re.openapi.yaml:
 * overview → themes[].longreads[].exercises[], материалы → items[].taskId,
 * задача → state/score/deadline/exercise.id.
 */
class LmsParseTest {

    private val overview = JSONObject(
        """
        {
          "id": 4813,
          "name": "Анализ данных",
          "isArchived": false,
          "state": "published",
          "publishDate": "2026-09-01T00:00:00+03:00",
          "publishedAt": "2026-09-01T00:00:00+03:00",
          "settings": {},
          "themes": [
            {
              "id": 91,
              "name": "Тема 1",
              "order": 1,
              "state": "published",
              "publishDate": "2026-09-01T00:00:00+03:00",
              "publishedAt": "2026-09-01T00:00:00+03:00",
              "longreads": [
                {
                  "id": 54041,
                  "type": "longread",
                  "name": "Лонгрид про pandas",
                  "state": "published",
                  "publishDate": "2026-09-01T00:00:00+03:00",
                  "publishedAt": "2026-09-01T00:00:00+03:00",
                  "exercises": [
                    {
                      "id": 48139,
                      "name": "Домашка 1",
                      "maxScore": 10,
                      "activity": { "id": 7, "name": "Домашнее задание", "weight": 0.25 },
                      "deadline": "2026-12-03T23:59:00+03:00"
                    },
                    {
                      "id": 48140,
                      "name": "Тест без дедлайна",
                      "maxScore": null,
                      "activity": { "id": 8, "name": "Тест" },
                      "deadline": null
                    }
                  ]
                }
              ]
            }
          ]
        }
        """.trimIndent()
    )

    @Test
    fun `курс читается из overview`() {
        val list = LmsParse.exercises(overview, "4813", "Анализ данных")
        assertEquals(2, list.size)

        val hw = list.first { it.exerciseId == "48139" }
        assertEquals("4813", hw.courseId)
        assertEquals("Анализ данных", hw.courseName)
        assertEquals("54041", hw.longreadId)
        assertEquals("Домашка 1", hw.title)
        assertEquals("Домашнее задание", hw.kind)
        assertEquals(10.0, hw.maxScore!!, 0.0001)
        assertEquals(0.25, hw.weight!!, 0.0001)
        // Дедлайн приходит со смещением +03:00; ожидание строим из тех же чисел.
        val expected = java.time.OffsetDateTime.parse("2026-12-03T23:59:00+03:00").toInstant()
        assertEquals(expected, hw.deadline)
    }

    @Test
    fun `работа без дедлайна попадает в список без времени`() {
        val list = LmsParse.exercises(overview, "4813", "Анализ данных")
        val noDeadline = list.first { it.exerciseId == "48140" }
        assertNull(noDeadline.deadline)
        assertNull(noDeadline.maxScore)
    }

    @Test
    fun `материалы дают taskId по названию`() {
        val body = JSONObject(
            """
            {
              "items": [
                { "id": 54041, "order": 1, "name": "Домашка 1", "taskId": 1468065, "viewType": "exerciseQuestions" },
                { "id": 54042, "order": 2, "name": "Текст", "viewType": "text" }
              ],
              "paging": { "limit": 100, "offset": 0, "totalCount": 2 }
            }
            """.trimIndent()
        )
        val tasks = LmsParse.materialTasks(body)
        assertEquals(1, tasks.size)
        assertEquals("1468065", tasks[0].taskId)
        assertEquals("Домашка 1", tasks[0].name)
    }

    @Test
    fun `задача переводит state в понятный статус`() {
        val body = JSONObject(
            """
            {
              "id": 1468065,
              "state": "evaluated",
              "score": 8,
              "deadline": "2026-12-03T23:59:00+03:00",
              "lateDays": 0,
              "exercise": { "id": 48139, "name": "Домашка 1" },
              "course": { "id": 4813, "name": "Анализ данных" }
            }
            """.trimIndent()
        )
        val task = LmsParse.task(body)!!
        assertEquals(TaskStatus.EVALUATED, task.status)
        assertEquals(8.0, task.score!!, 0.0001)
        assertEquals("48139", task.exerciseId)
    }

    @Test
    fun `неизвестный state не ломает разбор`() {
        val body = JSONObject("""{ "id": 1, "state": "brandNewState" }""")
        assertEquals(TaskStatus.UNKNOWN, LmsParse.task(body)!!.status)
    }

    @Test
    fun `коды состояний из спеки разбираются`() {
        val expected = mapOf(
            "backlog" to TaskStatus.NOT_STARTED,
            "inProgress" to TaskStatus.IN_PROGRESS,
            "submitted" to TaskStatus.SUBMITTED,
            "review" to TaskStatus.ON_REVIEW,
            "evaluated" to TaskStatus.EVALUATED,
            "failed" to TaskStatus.FAILED,
        )
        expected.forEach { (raw, status) ->
            assertEquals(raw, status, TaskStatus.from(raw))
        }
    }

    @Test
    fun `пустое дерево курса не падает`() {
        val empty = JSONObject("""{ "themes": [] }""")
        assertTrue(LmsParse.exercises(empty, "1", "Курс").isEmpty())
    }
}
