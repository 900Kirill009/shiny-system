package ru.cu.deadlines.net

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class UnauthorizedException : IOException("сессия истекла")

class ApiException(val code: Int, message: String) : IOException(message)

/** Минимальный HTTP-клиент: только GET, cookie в заголовке, JSON в ответе. */
class Http(
    private val baseUrl: String = BASE_URL,
    private val cookieProvider: () -> String?,
) {

    fun getJson(path: String): JSONObject {
        val cookie = cookieProvider()?.trim().orEmpty()
        if (cookie.isEmpty()) throw UnauthorizedException()

        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cookie", cookie)
            setRequestProperty("User-Agent", USER_AGENT)
            instanceFollowRedirects = false
        }

        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()

            when {
                code == 401 || code == 403 -> throw UnauthorizedException()
                code !in 200..299 -> throw ApiException(code, "HTTP $code: ${body.take(200)}")
                body.isBlank() -> throw ApiException(code, "пустой ответ")
                else -> return JSONObject(body)
            }
        } catch (e: UnauthorizedException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw e
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val BASE_URL = "https://my.centraluniversity.ru/api"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val USER_AGENT = "cu-deadlines-widget/0.1 (personal use)"
    }
}

/** Пути и разбор ответов LMS API. */
class LmsClient(private val http: Http) {

    fun me(): JSONObject = http.getJson("/micro-lms/students/me")

    fun courses(limit: Int = 50, offset: Int = 0): JSONObject =
        http.getJson("/micro-lms/courses/student?limit=$limit&offset=$offset")

    fun overview(courseId: String): JSONObject =
        http.getJson("/micro-lms/courses/${enc(courseId)}/overview")

    fun materials(longreadId: String, limit: Int = 100, offset: Int = 0): JSONObject =
        http.getJson("/micro-lms/longreads/${enc(longreadId)}/materials?limit=$limit&offset=$offset")

    fun task(taskId: String): JSONObject =
        http.getJson("/micro-lms/tasks/${enc(taskId)}")

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/** Проверка, что cookie живая: один запрос к профилю. */
fun verifyCookie(cookie: String): Result<Unit> = runCatching {
    val client = LmsClient(Http(cookieProvider = { cookie }))
    client.me()
    Unit
}
