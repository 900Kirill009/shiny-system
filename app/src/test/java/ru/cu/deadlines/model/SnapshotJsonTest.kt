package ru.cu.deadlines.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.Instant

class SnapshotJsonTest {

    private val fetchedAt: Instant = Instant.parse("2026-11-30T09:15:00Z")

    @Test
    fun `снимок переживает сериализацию один в один`() {
        val snapshot = Snapshot(
            fetchedAt = fetchedAt,
            entries = listOf(
                Entry(
                    exerciseId = "48139",
                    courseId = "4813",
                    courseName = "Анализ данных",
                    longreadId = "54041",
                    longreadName = "Тема 1",
                    title = "Домашка 1",
                    kind = "Домашнее задание",
                    deadline = Instant.parse("2026-12-03T20:59:00Z"),
                    maxScore = 10.0,
                    weight = 0.25,
                    taskId = "1468065",
                    status = TaskStatus.EVALUATED,
                    score = 8.5,
                    lateDays = 1,
                ),
                Entry(
                    exerciseId = "48140",
                    courseId = "4813",
                    courseName = "Анализ данных",
                    longreadId = "54041",
                    longreadName = "Тема 1",
                    title = "Без дедлайна",
                    kind = "Тест",
                    deadline = null,
                    maxScore = null,
                    statusError = "работа не найдена в материалах",
                ),
            ),
            longreads = mapOf(
                "54041" to CachedLongread(
                    fetchedAt = fetchedAt,
                    tasksByName = mapOf("Домашка 1" to "1468065"),
                )
            ),
        )

        val restored = SnapshotJson.fromJson(SnapshotJson.toJson(snapshot))
        assertNotNull(restored)
        assertEquals(snapshot, restored)
    }

    @Test
    fun `битый кэш не падает, а возвращает null`() {
        assertNull(SnapshotJson.fromJson("{это не json"))
        assertNull(SnapshotJson.fromJson(""))
        assertNull(SnapshotJson.fromJson(null))
    }

    @Test
    fun `статус из кэша читается по имени`() {
        val snapshot = Snapshot(
            fetchedAt = fetchedAt,
            entries = listOf(
                Entry(
                    exerciseId = "1",
                    courseId = "1",
                    courseName = "К",
                    longreadId = "1",
                    longreadName = "Т",
                    title = "Работа",
                    kind = "",
                    deadline = fetchedAt,
                    maxScore = null,
                    status = TaskStatus.ON_REVIEW,
                )
            ),
        )
        val restored = SnapshotJson.fromJson(SnapshotJson.toJson(snapshot))!!
        assertEquals(TaskStatus.ON_REVIEW, restored.entries.single().status)
    }
}
