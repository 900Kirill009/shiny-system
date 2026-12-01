package ru.cu.deadlines.spec

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Страховка от дрейфа спеки: если в новой версии пропадёт путь или поле,
 * которое читает приложение, тест упадёт раньше, чем это заметит пользователь.
 */
class SpecContractTest {

    private val specText: String by lazy { specFile().readText() }

    private val usedPaths = listOf(
        "/micro-lms/students/me",
        "/micro-lms/courses/student",
        "/micro-lms/courses/{courseId}/overview",
        "/micro-lms/longreads/{longreadId}/materials",
        "/micro-lms/tasks/{taskId}",
    )

    @Test
    fun `все используемые пути есть в спеке`() {
        usedPaths.forEach { path ->
            assertTrue("в спеке нет пути $path", specText.contains("\n  $path:"))
        }
    }

    @Test
    fun `поля курсов и overview на месте`() {
        assertFields("ListStudentCoursesResponse", "items")
        assertFields("CourseSummaryItem", "id", "name", "isArchived")
        assertFields("CourseOverviewByIdResponse", "id", "name", "themes")
        assertFields("CourseThemeItem", "longreads")
        assertFields("LongreadItem", "id", "name", "exercises")
        assertFields("ExerciseItem", "id", "name", "activity", "deadline", "maxScore")
        assertFields("ActivityDefinition", "name")
    }

    @Test
    fun `пагинация и материалы совпадают с ожиданиями`() {
        assertFields("Paging", "limit", "offset", "totalCount")
        assertFields("LongreadMaterialsByIdResponse", "items", "paging")
        assertTrue("в материалах нет taskId", specText.contains("      taskId:"))
        assertFields("LongreadExerciseQuestionsMaterialItem", "name", "order", "taskId")
    }

    @Test
    fun `задача содержит статус, балл и срок`() {
        assertFields("TaskByIdResponse", "id", "state", "score", "deadline", "lateDays", "exercise")
        assertFields("TaskExercise", "id")
    }

    @Test
    fun `коды состояний задачи те же, что разбирает приложение`() {
        val block = block("TaskState")
        listOf("backlog", "inProgress", "submitted", "review", "evaluated", "failed").forEach { code ->
            assertTrue("в TaskState нет кода $code", block.contains("\"$code\""))
        }
    }

    @Test
    fun `дедлайн — дата-время с часовым поясом`() {
        val block = block("Deadline")
        assertTrue("Deadline должен быть date-time", block.contains("format: date-time"))
    }

    private fun assertFields(schema: String, vararg fields: String) {
        val text = block(schema)
        fields.forEach { field ->
            assertTrue("в схеме $schema нет поля $field", text.contains("      $field:"))
        }
    }

    /** Вырезает блок схемы по отступу: свойства идут с шести пробелов. */
    private fun block(schema: String): String {
        val lines = specText.lines()
        val start = lines.indexOfFirst { it.trimEnd() == "    $schema:" }
        assertTrue("в спеке нет схемы $schema", start >= 0)

        val builder = StringBuilder()
        var i = start + 1
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank() || line.startsWith("      ")) {
                builder.appendLine(line)
                i++
            } else {
                break
            }
        }
        return builder.toString()
    }

    private fun specFile(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val candidate = File(dir, "spec/lmsapi.re.openapi.yaml")
            if (candidate.exists()) return candidate
            dir = dir?.parentFile
        }
        error("не найден spec/lmsapi.re.openapi.yaml рядом с ${System.getProperty("user.dir")}")
    }
}
