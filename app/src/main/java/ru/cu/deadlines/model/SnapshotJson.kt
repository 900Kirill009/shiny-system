package ru.cu.deadlines.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Кэш снимка на диске. Формат намеренно простой: один JSON-файл. */
object SnapshotJson {

    fun toJson(snapshot: Snapshot): String {
        val root = JSONObject()
        root.put("version", 3)
        root.put("fetchedAt", snapshot.fetchedAt.toString())

        val entries = JSONArray()
        snapshot.entries.forEach { e ->
            entries.put(
                JSONObject()
                    .put("exerciseId", e.exerciseId)
                    .put("courseId", e.courseId)
                    .put("courseName", e.courseName)
                    .put("longreadId", e.longreadId)
                    .put("longreadName", e.longreadName)
                    .put("title", e.title)
                    .put("kind", e.kind)
                    .put("deadline", e.deadline?.toString() ?: JSONObject.NULL)
                    .put("maxScore", e.maxScore ?: JSONObject.NULL)
                    .put("weight", e.weight ?: JSONObject.NULL)
                    .put("taskId", e.taskId ?: JSONObject.NULL)
                    .put("status", e.status.name)
                    .put("score", e.score ?: JSONObject.NULL)
                    .put("lateDays", e.lateDays ?: JSONObject.NULL)
                    .put("themeId", e.themeId ?: JSONObject.NULL)
                    .put("archived", e.archived)
                    .put("statusError", e.statusError ?: JSONObject.NULL)
            )
        }
        root.put("entries", entries)

        val longreads = JSONObject()
        snapshot.longreads.forEach { (id, cached) ->
            val tasks = JSONObject()
            cached.tasksByName.forEach { (name, taskId) -> tasks.put(name, taskId) }
            longreads.put(
                id,
                JSONObject()
                    .put("fetchedAt", cached.fetchedAt.toString())
                    .put("tasks", tasks)
            )
        }
        root.put("longreads", longreads)
        return root.toString()
    }

    fun fromJson(text: String?): Snapshot? {
        if (text.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(text)
            val fetchedAt = Instant.parse(root.getString("fetchedAt"))
            val entriesArr = root.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until entriesArr.length()).mapNotNull { i ->
                val o = entriesArr.optJSONObject(i) ?: return@mapNotNull null
                Entry(
                    exerciseId = o.getString("exerciseId"),
                    courseId = o.getString("courseId"),
                    courseName = o.getString("courseName"),
                    longreadId = o.getString("longreadId"),
                    longreadName = o.getString("longreadName"),
                    title = o.getString("title"),
                    kind = o.optString("kind"),
                    deadline = if (o.isNull("deadline")) null else Instant.parse(o.getString("deadline")),
                    maxScore = if (o.isNull("maxScore")) null else o.getDouble("maxScore"),
                    weight = if (o.isNull("weight")) null else o.getDouble("weight"),
                    taskId = if (o.isNull("taskId")) null else o.getString("taskId"),
                    status = runCatching { TaskStatus.valueOf(o.optString("status")) }
                        .getOrDefault(TaskStatus.UNKNOWN),
                    score = if (o.isNull("score")) null else o.getDouble("score"),
                    lateDays = if (o.isNull("lateDays")) null else o.getInt("lateDays"),
                    themeId = if (o.isNull("themeId")) null else o.optString("themeId").takeIf { it.isNotBlank() },
                    archived = o.optBoolean("archived", false),
                    statusError = if (o.isNull("statusError")) null else o.optString("statusError").takeIf { it.isNotBlank() },
                )
            }
            val longreadsObj = root.optJSONObject("longreads") ?: JSONObject()
            val longreads = buildMap {
                longreadsObj.keys().forEach { key ->
                    val o = longreadsObj.optJSONObject(key) ?: return@forEach
                    val tasks = o.optJSONObject("tasks") ?: JSONObject()
                    put(
                        key,
                        CachedLongread(
                            fetchedAt = Instant.parse(o.getString("fetchedAt")),
                            tasksByName = tasks.asStringMap(),
                        )
                    )
                }
            }
            Snapshot(fetchedAt = fetchedAt, entries = entries, longreads = longreads)
        }.getOrNull()
    }

    private fun JSONObject.asStringMap(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val iterator = keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            result[key] = getString(key)
        }
        return result
    }
}
