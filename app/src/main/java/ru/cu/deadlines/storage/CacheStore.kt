package ru.cu.deadlines.storage

import android.content.Context
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.model.SnapshotJson
import java.io.File
import java.time.Instant

/** Состояние последней попытки обновления — его видно в виджете. */
enum class RefreshState { NEVER, OK, SESSION_EXPIRED, ERROR }

/**
 * Кэш снимка: один файл в приватной папке приложения.
 * Пишем через временный файл, чтобы виджет не прочитал половину.
 */
class CacheStore(context: Context) {

    private val file = File(context.filesDir, "snapshot.json")
    private val meta = context.getSharedPreferences("meta", Context.MODE_PRIVATE)

    fun read(): Snapshot? =
        runCatching { SnapshotJson.fromJson(file.takeIf { it.exists() }?.readText()) }.getOrNull()

    fun write(snapshot: Snapshot) {
        val tmp = File(file.parentFile, "snapshot.json.tmp")
        tmp.writeText(SnapshotJson.toJson(snapshot))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        setState(RefreshState.OK, null)
    }

    fun state(): RefreshState =
        runCatching { RefreshState.valueOf(meta.getString(KEY_STATE, null) ?: RefreshState.NEVER.name) }
            .getOrDefault(RefreshState.NEVER)

    fun lastError(): String? = meta.getString(KEY_ERROR, null)

    fun lastAttemptAt(): Instant? =
        meta.getLong(KEY_ATTEMPT, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    fun setState(state: RefreshState, error: String?) {
        meta.edit()
            .putString(KEY_STATE, state.name)
            .putString(KEY_ERROR, error)
            .putLong(KEY_ATTEMPT, System.currentTimeMillis())
            .apply()
    }

    fun notifiedKeys(): Set<String> =
        meta.getStringSet(KEY_NOTIFIED, emptySet()) ?: emptySet()

    fun markNotified(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val merged = notifiedKeys() + keys
        val trimmed = merged.toList().takeLast(500).toSet()
        meta.edit().putStringSet(KEY_NOTIFIED, trimmed).apply()
    }

    companion object {
        private const val KEY_STATE = "refresh_state"
        private const val KEY_ERROR = "refresh_error"
        private const val KEY_ATTEMPT = "refresh_attempt"
        private const val KEY_NOTIFIED = "notified_keys"
    }
}
