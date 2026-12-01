package ru.cu.deadlines.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

/** Состояние задачи в LMS, переведённое в понятные слова. */
enum class TaskStatus(val label: String) {
    NOT_STARTED("не начато"),
    IN_PROGRESS("в работе"),
    SUBMITTED("сдано"),
    ON_REVIEW("на проверке"),
    EVALUATED("оценено"),
    FAILED("не сдано"),
    UNKNOWN("статус ?");

    /** Уже отправлено преподавателю — напоминать не нужно. */
    val isHandedIn: Boolean
        get() = this == SUBMITTED || this == ON_REVIEW || this == EVALUATED

    companion object {
        fun from(raw: String?, score: Double? = null): TaskStatus = when (raw) {
            "backlog" -> NOT_STARTED
            "inProgress" -> IN_PROGRESS
            "submitted" -> SUBMITTED
            "review" -> ON_REVIEW
            "evaluated" -> EVALUATED
            "failed" -> FAILED
            else -> UNKNOWN
        }
    }
}

data class Course(
    val id: String,
    val name: String,
    val isArchived: Boolean,
)

/** Работа из дерева курса: то, у чего есть дедлайн. */
data class ExerciseRef(
    val courseId: String,
    val courseName: String,
    val longreadId: String,
    val longreadName: String,
    val exerciseId: String,
    val title: String,
    val kind: String,
    val deadline: Instant?,
    val maxScore: Double?,
    /** Вес типа работы (доля в оценке за семестр) из activity.weight. */
    val weight: Double? = null,
    /** Тема курса — нужна для прямой ссылки на страницу работы. */
    val themeId: String? = null,
    val courseArchived: Boolean = false,
)

/** Задача из материалов лонгрида: здесь появляется taskId. */
data class MaterialTask(
    val taskId: String,
    val order: Int?,
    val name: String,
)

/** Ответ /micro-lms/tasks/{taskId}. */
data class TaskInfo(
    val id: String,
    val status: TaskStatus,
    val score: Double?,
    val deadline: Instant?,
    val lateDays: Int?,
    val exerciseId: String?,
)

object LmsParse {

    fun courses(body: JSONObject): List<Course> {
        val items = body.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val c = items.optJSONObject(i) ?: return@mapNotNull null
            val id = c.optId("id") ?: return@mapNotNull null
            Course(
                id = id,
                name = c.optString("name").ifBlank { "Курс" },
                isArchived = c.optBoolean("isArchived", false),
            )
        }
    }

    fun totalCount(body: JSONObject): Int? =
        body.optJSONObject("paging")?.let { p ->
            if (p.has("totalCount")) p.optInt("totalCount") else null
        }

    /** themes[].longreads[].exercises[] → плоский список работ с дедлайнами. */
    fun exercises(
        body: JSONObject,
        courseId: String,
        courseName: String,
        courseArchived: Boolean = false,
    ): List<ExerciseRef> {
        val result = mutableListOf<ExerciseRef>()
        val themes = body.optJSONArray("themes") ?: return emptyList()
        for (t in 0 until themes.length()) {
            val theme = themes.optJSONObject(t) ?: continue
            val themeId = theme.optId("id")
            val longreads = theme.optJSONArray("longreads") ?: continue
            for (l in 0 until longreads.length()) {
                val longread = longreads.optJSONObject(l) ?: continue
                val longreadId = longread.optId("id") ?: continue
                val longreadName = longread.optString("name")
                val exercises = longread.optJSONArray("exercises") ?: continue
                for (e in 0 until exercises.length()) {
                    val ex = exercises.optJSONObject(e) ?: continue
                    val exerciseId = ex.optId("id") ?: continue
                    val activity = ex.optJSONObject("activity")
                    result += ExerciseRef(
                        courseId = courseId,
                        courseName = courseName,
                        longreadId = longreadId,
                        longreadName = longreadName,
                        exerciseId = exerciseId,
                        title = ex.optString("name").ifBlank { longreadName },
                        kind = activity?.optString("name").orEmpty(),
                        deadline = ex.optInstant("deadline"),
                        maxScore = ex.optDoubleOrNull("maxScore"),
                        weight = activity?.optDoubleOrNull("weight"),
                        themeId = themeId,
                        courseArchived = courseArchived,
                    )
                }
            }
        }
        return result
    }

    /** Материалы лонгрида → задачи, у которых есть taskId. */
    fun materialTasks(body: JSONObject): List<MaterialTask> {
        val items = body.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val m = items.optJSONObject(i) ?: return@mapNotNull null
            val taskId = m.optId("taskId") ?: return@mapNotNull null
            MaterialTask(
                taskId = taskId,
                order = if (m.has("order")) m.optInt("order") else null,
                name = m.optString("name"),
            )
        }
    }

    fun task(body: JSONObject): TaskInfo? {
        val id = body.optId("id") ?: return null
        val score = body.optDoubleOrNull("score")
        return TaskInfo(
            id = id,
            status = TaskStatus.from(body.optString("state", ""), score),
            score = score,
            deadline = body.optInstant("deadline"),
            lateDays = body.optIntOrNull("lateDays"),
            exerciseId = body.optJSONObject("exercise")?.optId("id"),
        )
    }
}

internal fun JSONObject.optId(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key) ?: return null
    val text = raw.toString().trim()
    return text.ifBlank { null }
}

internal fun JSONObject.optInstant(key: String): Instant? {
    if (!has(key) || isNull(key)) return null
    val text = optString(key).trim()
    if (text.isEmpty()) return null
    return runCatching { OffsetDateTime.parse(text).toInstant() }
        .recoverCatching { Instant.parse(text) }
        .getOrNull()
}

internal fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return when (val v = opt(key)) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull()
        else -> null
    }
}

internal fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val v = opt(key)) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }
}

internal fun JSONArray.lengthSafe(): Int = length()
