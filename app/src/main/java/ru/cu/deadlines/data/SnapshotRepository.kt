package ru.cu.deadlines.data

import ru.cu.deadlines.model.DeadlineFilters
import ru.cu.deadlines.model.CachedLongread
import ru.cu.deadlines.model.Course
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.LmsParse
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.model.TaskStatus
import ru.cu.deadlines.model.toEntry
import ru.cu.deadlines.net.Http
import ru.cu.deadlines.net.LmsClient
import ru.cu.deadlines.net.UnauthorizedException
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.RefreshState
import ru.cu.deadlines.storage.SessionStore
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

sealed interface RefreshOutcome {
    data class Success(val snapshot: Snapshot) : RefreshOutcome
    data class Cached(val snapshot: Snapshot, val error: String?) : RefreshOutcome
    data object SessionExpired : RefreshOutcome
    data class Failed(val error: String) : RefreshOutcome
}

/** Счётчик сетевых запросов: обновление не должно превращаться в шквал. */
internal class Budget(private val max: Int) {
    var used = 0
        private set

    val exhausted: Boolean get() = used >= max

    fun take(): Boolean {
        if (used >= max) return false
        used++
        return true
    }
}

/**
 * Собирает снимок дедлайнов и статусов.
 *
 * Дедлайны — один запрос на курс (overview). Статусы дороже: сначала материалы
 * лонгрида (там taskId), потом сама задача. Поэтому статусы докачиваются порциями:
 * только работы в окне ±21 день и не больше MAX_TASKS за обновление, начиная
 * с ближайших. Остальным остаётся статус из прошлого снимка.
 */
class SnapshotRepository(
    private val session: SessionStore,
    private val cache: CacheStore,
    private val filtersProvider: () -> DeadlineFilters = { DeadlineFilters.DEFAULT },
    private val clientFactory: (String) -> LmsClient = { cookie ->
        LmsClient(Http(cookieProvider = { cookie }))
    },
) {

    fun refresh(now: Instant = Instant.now()): RefreshOutcome {
        val cookie = session.cookie
        if (cookie.isNullOrBlank()) {
            cache.setState(RefreshState.SESSION_EXPIRED, null)
            return RefreshOutcome.SessionExpired
        }

        val client = clientFactory(cookie)
        val previous = cache.read()

        return try {
            val snapshot = build(client, previous, now)
            cache.write(snapshot)
            RefreshOutcome.Success(snapshot)
        } catch (e: UnauthorizedException) {
            cache.setState(RefreshState.SESSION_EXPIRED, "сессия истекла")
            RefreshOutcome.SessionExpired
        } catch (e: Exception) {
            val message = e.message ?: e::class.java.simpleName
            cache.setState(RefreshState.ERROR, message)
            if (previous != null) RefreshOutcome.Cached(previous, message) else RefreshOutcome.Failed(message)
        }
    }

    private fun build(client: LmsClient, previous: Snapshot?, now: Instant): Snapshot {
        val budget = Budget(MAX_REQUESTS)

        val courses = loadCourses(client, budget)
        val fresh = mutableListOf<Entry>()
        for (course in courses.take(MAX_COURSES)) {
            if (!budget.take()) break
            runCatching { client.overview(course.id) }
                .onSuccess { body ->
                    fresh.addAll(
                        LmsParse.exercises(body, course.id, course.name, course.isArchived)
                            .map { it.toEntry() }
                    )
                }
        }

        val previousById = previous?.entries?.associateBy { it.exerciseId }.orEmpty()
        val entries = fresh.map { entry ->
            val old = previousById[entry.exerciseId]
            if (old != null && old.deadline == entry.deadline) {
                entry.copy(
                    taskId = old.taskId,
                    status = old.status,
                    score = old.score,
                    lateDays = old.lateDays,
                    statusError = old.statusError,
                )
            } else {
                entry
            }
        }.toMutableList()

        val longreads = (previous?.longreads ?: emptyMap()).toMutableMap()

        val windowStart = now.minus(WINDOW_PAST)
        val windowEnd = now.plus(WINDOW_FUTURE)
        val filters = filtersProvider()
        val candidates = filters.apply(entries, now)
            .filter { d -> !d.deadline!!.isBefore(windowStart) && !d.deadline!!.isAfter(windowEnd) }
            .sortedBy { abs(Duration.between(now, it.deadline!!).toMinutes()) }

        var tasksFetched = 0
        for (candidate in candidates) {
            if (tasksFetched >= MAX_TASKS || budget.exhausted) break

            val lookup = candidate.taskId
                ?.let { TaskLookup(it, loaded = true) }
                ?: resolveTask(client, candidate, longreads, now, budget)
            val index = entries.indexOfFirst { it.exerciseId == candidate.exerciseId }

            val taskId = lookup.taskId
            if (taskId == null) {
                // Материалы загрузились, а задачи с таким названием нет —
                // это обычно работа другой группы или другого преподавателя.
                if (index >= 0 && lookup.loaded) {
                    entries[index] = entries[index].copy(taskId = null, statusError = ERR_NOT_FOUND)
                }
                continue
            }

            if (!budget.take()) break
            val info = runCatching { client.task(taskId) }.getOrNull() ?: continue
            tasksFetched++

            val parsed = LmsParse.task(info) ?: continue
            if (parsed.exerciseId != null && parsed.exerciseId != candidate.exerciseId) {
                if (index >= 0) {
                    entries[index] = entries[index].copy(
                        taskId = null,
                        status = TaskStatus.UNKNOWN,
                        score = null,
                        lateDays = null,
                        statusError = ERR_OTHER_GROUP,
                    )
                }
                continue
            }

            if (index < 0) continue
            entries[index] = entries[index].copy(
                taskId = taskId,
                status = parsed.status,
                score = parsed.score,
                lateDays = parsed.lateDays,
                statusError = null,
            )
        }

        return Snapshot(fetchedAt = now, entries = entries, longreads = longreads)
    }

    private fun loadCourses(client: LmsClient, budget: Budget): List<Course> {
        val all = mutableListOf<Course>()
        var offset = 0
        for (page in 0 until MAX_COURSE_PAGES) {
            if (!budget.take()) break
            val body = client.courses(limit = COURSE_PAGE, offset = offset)
            val items = LmsParse.courses(body)
            all += items
            offset += items.size
            val total = LmsParse.totalCount(body)
            val hasMore = when {
                items.isEmpty() -> false
                total != null -> offset < total
                else -> items.size == COURSE_PAGE
            }
            if (!hasMore) break
        }
        return all
    }

    /**
     * taskId живёт только в материалах лонгрида и меняется редко,
     * поэтому карта «название работы → taskId» кэшируется на сутки.
     * [TaskLookup.loaded] = материалы реально прочитаны, поэтому «не нашли»
     * означает чужую работу, а не сетевой сбой.
     */
    private fun resolveTask(
        client: LmsClient,
        entry: Entry,
        longreads: MutableMap<String, CachedLongread>,
        now: Instant,
        budget: Budget,
    ): TaskLookup {
        val cached = longreads[entry.longreadId]
        val cacheFresh = cached != null && Duration.between(cached.fetchedAt, now) < LONGREAD_TTL

        val byName: Map<String, String>
        val loaded: Boolean
        if (cacheFresh) {
            byName = cached!!.tasksByName
            loaded = true
        } else {
            val tasks = mutableMapOf<String, String>()
            var pagesLoaded = 0
            var offset = 0
            for (page in 0 until MAX_MATERIAL_PAGES) {
                if (!budget.take()) break
                val body = runCatching {
                    client.materials(entry.longreadId, limit = MATERIAL_PAGE, offset = offset)
                }.getOrNull() ?: break
                pagesLoaded++
                val items = LmsParse.materialTasks(body)
                items.forEach { if (it.name.isNotBlank()) tasks[it.name.trim()] = it.taskId }
                offset += items.size
                val total = LmsParse.totalCount(body)
                val hasMore = when {
                    items.isEmpty() -> false
                    total != null -> offset < total
                    else -> items.size == MATERIAL_PAGE
                }
                if (!hasMore) break
            }
            // Пустой ответ из-за сбоя не кэшируем: иначе «работа не найдена» врёт сутки.
            if (pagesLoaded > 0) longreads[entry.longreadId] = CachedLongread(fetchedAt = now, tasksByName = tasks)
            byName = tasks
            loaded = pagesLoaded > 0
        }

        val key = entry.title.trim()
        byName[key]?.let { return TaskLookup(it, loaded) }
        byName.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?.let { return TaskLookup(it.value, loaded) }
        if (byName.size == 1) return TaskLookup(byName.values.first(), loaded)
        return TaskLookup(null, loaded)
    }

    /** Результат поиска задачи в материалах лонгрида. */
    private data class TaskLookup(val taskId: String?, val loaded: Boolean)

    companion object {
        const val ERR_NOT_FOUND = "работа не найдена в материалах"
        const val ERR_OTHER_GROUP = "задание другой группы"

        const val MAX_REQUESTS = 90
        const val MAX_TASKS = 30
        const val MAX_COURSES = 10
        const val MAX_COURSE_PAGES = 5
        const val COURSE_PAGE = 50
        const val MATERIAL_PAGE = 100
        const val MAX_MATERIAL_PAGES = 5
        val WINDOW_PAST: Duration = Duration.ofDays(21)
        val WINDOW_FUTURE: Duration = Duration.ofDays(21)
        val LONGREAD_TTL: Duration = Duration.ofHours(24)
        val CACHE_TTL: Duration = Duration.ofMinutes(15)
    }
}
