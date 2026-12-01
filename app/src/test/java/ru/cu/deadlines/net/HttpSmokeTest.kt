package ru.cu.deadlines.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Тест на настоящих сокетах: локальный сервер на ServerSocket, без заглушек.
 * Проверяем, что клиент реально шлёт Cookie, понимает 401 и правильно строит путь.
 */
class HttpSmokeTest {

    private lateinit var server: ServerSocket
    private var serverThread: Thread? = null
    private val seenCookie = AtomicReference<String?>(null)
    private val seenPath = AtomicReference<String?>(null)
    private val calls = AtomicInteger(0)

    @Before
    fun start() {
        server = ServerSocket(0)
        serverThread = thread(isDaemon = true, name = "test-http") {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                    val requestLine = reader.readLine() ?: return@use
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val name = line.substringBefore(':', "").trim()
                        if (name.isNotEmpty()) headers[name.lowercase()] = line.substringAfter(':').trim()
                    }

                    calls.incrementAndGet()
                    val path = requestLine.split(' ').getOrNull(1).orEmpty()
                    seenPath.set(path)
                    seenCookie.set(headers["cookie"])

                    val (code, body) = when {
                        path.endsWith("/tasks/777") -> 401 to """{"title":"Unauthorized","status":401}"""
                        path.endsWith("/tasks/500") -> 500 to """{"title":"Internal","status":500}"""
                        path.startsWith("/api/micro-lms/longreads/") -> 200 to
                            """{"items":[],"paging":{"limit":100,"offset":0,"totalCount":0}}"""
                        else -> 200 to """{"id":1,"name":"Студент"}"""
                    }

                    val bytes = body.toByteArray(Charsets.UTF_8)
                    val response = buildString {
                        append("HTTP/1.1 $code Status\r\n")
                        append("Content-Type: application/json\r\n")
                        append("Content-Length: ${bytes.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }.toByteArray(Charsets.UTF_8)

                    client.getOutputStream().apply {
                        write(response)
                        write(bytes)
                        flush()
                    }
                }
            }
        }
    }

    @After
    fun stop() {
        server.close()
        serverThread?.join(1000)
    }

    private fun client(cookie: String?): Http =
        Http(baseUrl = "http://127.0.0.1:${server.localPort}/api", cookieProvider = { cookie })

    @Test
    fun `cookie уходит в заголовке и ответ разбирается`() {
        val body = LmsClient(client("session=abc; other=1")).me()
        assertEquals("Студент", body.getString("name"))
        assertEquals("session=abc; other=1", seenCookie.get())
        assertEquals("/api/micro-lms/students/me", seenPath.get())
    }

    @Test
    fun `401 превращается в понятное исключение`() {
        assertThrows(UnauthorizedException::class.java) {
            client("session=abc").getJson("/micro-lms/tasks/777")
        }
    }

    @Test
    fun `без cookie запрос даже не уходит`() {
        val before = calls.get()
        assertThrows(UnauthorizedException::class.java) { client(null).getJson("/micro-lms/students/me") }
        assertEquals(before, calls.get())
    }

    @Test
    fun `пути материалов и overview собираются с id`() {
        LmsClient(client("a=1")).materials("54041", limit = 100, offset = 0)
        assertTrue(
            "путь материалов: ${seenPath.get()}",
            seenPath.get()!!.startsWith("/api/micro-lms/longreads/54041/materials"),
        )
        LmsClient(client("a=1")).overview("4813")
        assertEquals("/api/micro-lms/courses/4813/overview", seenPath.get())
    }

    @Test
    fun `прочие ошибки сервера дают ApiException с кодом`() {
        val thrown = assertThrows(ApiException::class.java) {
            client("a=1").getJson("/micro-lms/tasks/500")
        }
        assertEquals(500, thrown.code)
    }
}
