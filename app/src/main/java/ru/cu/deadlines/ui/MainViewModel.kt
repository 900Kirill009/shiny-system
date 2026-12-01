package ru.cu.deadlines.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.cu.deadlines.data.RefreshOutcome
import ru.cu.deadlines.data.SnapshotRepository
import ru.cu.deadlines.model.DeadlineFilters
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.notify.Notifications
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.CookieInput
import ru.cu.deadlines.storage.RefreshState
import ru.cu.deadlines.storage.SessionStore
import ru.cu.deadlines.storage.SettingsStore
import ru.cu.deadlines.widget.WidgetRenderer
import java.time.Instant

data class UiState(
    val cookieSet: Boolean = false,
    val cookieMask: String = "",
    val snapshot: Snapshot? = null,
    val entries: List<Entry> = emptyList(),
    val filters: DeadlineFilters = DeadlineFilters.DEFAULT,
    val activityCounts: Map<String, Int> = emptyMap(),
    val refreshState: RefreshState = RefreshState.NEVER,
    val refreshing: Boolean = false,
    val message: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val session = SessionStore(application)
    private val cache = CacheStore(application)
    private val settings = SettingsStore(application)
    private val repository = SnapshotRepository(
        session = session,
        cache = cache,
        filtersProvider = { settings.filters },
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        val snapshot = cache.read()
        val filters = settings.filters
        _state.update {
            it.copy(
                cookieSet = session.hasCookie,
                cookieMask = CookieInput.mask(session.cookie?.substringAfter('=')),
                snapshot = snapshot,
                entries = snapshot?.let { s -> filters.apply(s.entries, Instant.now()) }.orEmpty(),
                filters = filters,
                activityCounts = settings.activityCounts,
                refreshState = cache.state(),
            )
        }
    }

    /** Принимает и просто значение bff.cookie, и строку вида «bff.cookie=…». */
    fun saveCookie(raw: String) {
        val normalized = CookieInput.normalize(raw)
        if (normalized == null) {
            _state.update { it.copy(message = "Не похоже на cookie: нужно значение bff.cookie (обычно 40+ символов)") }
            return
        }
        session.cookie = normalized
        _state.update { it.copy(message = null) }
        reload()
        refresh()
    }

    fun clearSession() {
        session.clear()
        WidgetRenderer.renderAll(getApplication())
        _state.update { it.copy(message = "Cookie удалена, виджеты показывают кэш") }
        reload()
    }

    fun setFilters(filters: DeadlineFilters) {
        settings.filters = filters
        reload()
        WidgetRenderer.renderAll(getApplication())
    }

    /** Сколько работ такого типа за семестр: нужно для доли одной работы. */
    fun setActivityCount(key: String, count: Int?) {
        val counts = settings.activityCounts.toMutableMap()
        if (count == null || count <= 0) counts.remove(key) else counts[key] = count
        settings.activityCounts = counts
        reload()
        WidgetRenderer.renderAll(getApplication())
    }

    fun refresh() {
        if (_state.value.refreshing) return
        if (!session.hasCookie) {
            _state.update { it.copy(message = "Сначала добавьте cookie bff.cookie") }
            return
        }
        _state.update { it.copy(refreshing = true, message = null) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { repository.refresh() }
            val context = getApplication<Application>()
            withContext(Dispatchers.IO) {
                WidgetRenderer.renderAll(context)
                cache.read()?.let { Notifications.fire(context, it) }
            }
            reload()
            val message = when (outcome) {
                is RefreshOutcome.Success -> "Обновлено: ${outcome.snapshot.entries.size} работ"
                is RefreshOutcome.Cached -> "Показан кэш: ${outcome.error ?: "сеть недоступна"}"
                RefreshOutcome.SessionExpired -> "Сессия истекла — вставьте новую cookie bff.cookie"
                is RefreshOutcome.Failed -> "Не удалось обновить: ${outcome.error}"
            }
            _state.update { it.copy(refreshing = false, message = message) }
        }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }
}
