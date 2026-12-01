package ru.cu.deadlines.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Шифрование коротких секретов ключом из Android Keystore (AES-256-GCM).
 * Ключ не покидает защищённое хранилище устройства, в файлах лежит только шифротекст.
 * Замена устаревшему androidx.security.crypto (EncryptedSharedPreferences).
 */
internal class KeystoreSecret(private val alias: String = DEFAULT_ALIAS) {

    fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key())
        }
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
    }.getOrNull()

    fun decrypt(stored: String?): String? {
        if (stored.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            if (bytes.size <= IV_SIZE) return null
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(
                    Cipher.DECRYPT_MODE,
                    key(),
                    GCMParameterSpec(TAG_BITS, bytes.copyOfRange(0, IV_SIZE)),
                )
            }
            String(cipher.doFinal(bytes.copyOfRange(IV_SIZE, bytes.size)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun reset() {
        runCatching { keyStore().deleteEntry(alias) }
    }

    private fun key(): SecretKey {
        val store = keyStore()
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        const val DEFAULT_ALIAS = "cu_session_v1"
    }
}

/** Сессия LMS: одна строка cookie, зашифрованная на устройстве. В логи не попадает. */
class SessionStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("session_secure", Context.MODE_PRIVATE)
    private val secret = KeystoreSecret()

    var cookie: String?
        get() = secret.decrypt(prefs.getString(KEY_COOKIE, null))
        set(value) {
            val normalized = value?.takeIf { it.isNotBlank() }
            prefs.edit().apply {
                if (normalized == null) remove(KEY_COOKIE)
                else secret.encrypt(normalized)?.let { putString(KEY_COOKIE, it) }
            }.apply()
        }

    val hasCookie: Boolean get() = !cookie.isNullOrBlank()

    fun clear() {
        prefs.edit().remove(KEY_COOKIE).apply()
        secret.reset()
    }

    companion object {
        private const val KEY_COOKIE = "cookie_v1"
    }
}

/**
 * Разбор вставленной cookie. Всё, что нужно приложению, — значение cookie `bff.cookie`,
 * поэтому пользователь может вставить только его, без имени и знака «=».
 */
object CookieInput {

    const val NAME = "bff.cookie"
    private const val MIN_LENGTH = 8
    private const val MAX_LENGTH = 4096
    private val ALLOWED = Regex("^[A-Za-z0-9._~+/=%\\-]+$")

    /** Возвращает строку «bff.cookie=значение» или null, если это не похоже на cookie. */
    fun normalize(raw: String?): String? {
        val value = extract(raw) ?: return null
        return "$NAME=$value"
    }

    /** Только значение cookie — для показа и для отправки в запросе. */
    fun extract(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = raw
            .replace("\r\n", ";")
            .replace('\n', ';')
            .replace('\r', ';')
            .replace("Cookie:", "", ignoreCase = true)
            .trim()

        val pairs = text.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val named = pairs.firstOrNull { pair ->
            pair.substringBefore('=', "").trim().equals(NAME, ignoreCase = true)
        }
        val rawValue = when {
            named != null -> named.substringAfter('=')
            pairs.size == 1 -> pairs.single()
            else -> return null
        }
        val value = rawValue.trim().trim('"', '\'').trim()
        return value.takeIf { isValid(it) }
    }

    fun isValid(value: String): Boolean =
        value.length in MIN_LENGTH..MAX_LENGTH && ALLOWED.matches(value)

    /** «…a1b2» для экрана настроек: полное значение наружу не показываем. */
    fun mask(value: String?): String =
        if (value.isNullOrBlank()) "" else "…" + value.takeLast(4)
}
