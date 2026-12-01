package ru.cu.deadlines.storage

import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.content.Context

/**
 * Сессия LMS: одна строка cookie, зашифрованная на устройстве.
 * В логи не попадает никогда.
 */
class SessionStore(private val context: Context) {

    private val prefs by lazy {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "session",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var cookie: String?
        get() = prefs.getString(KEY_COOKIE, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_COOKIE) else putString(KEY_COOKIE, value)
            }.apply()
        }

    val hasCookie: Boolean get() = !cookie.isNullOrBlank()

    fun clear() = prefs.edit().remove(KEY_COOKIE).apply()

    companion object {
        private const val KEY_COOKIE = "cookie"
    }
}

/** Приводит вставленную строку к виду «name=value; name2=value2». */
object CookieInput {

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = raw
            .substringAfter("Cookie:", raw)
            .replace("\r\n", ";")
            .replace('\n', ';')
            .replace('\r', ';')
            .trim()
            .removeSuffix(";")
            .trim()
        if (text.isEmpty()) return null
        val pairs = text.split(";")
            .map { it.trim() }
            .filter { it.contains("=") && it.substringBefore("=").isNotBlank() }
        if (pairs.isEmpty()) return null
        return pairs.joinToString("; ")
    }
}
