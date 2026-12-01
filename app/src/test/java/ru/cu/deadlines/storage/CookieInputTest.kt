package ru.cu.deadlines.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CookieInputTest {

    @Test
    fun `строка из браузера приводится к одному виду`() {
        val raw = "  session=abc123;  csrftoken=xyz ; path=/ \n"
        val normalized = CookieInput.normalize(raw)
        // path=/ — тоже кука с '=', но она не нужна серверу; главное — не потерять значения.
        assertEquals("session=abc123; csrftoken=xyz; path=/", normalized)
    }

    @Test
    fun `префикс Cookie и переводы строк убираются`() {
        val raw = "Cookie: a=1\r\nb=2"
        assertEquals("a=1; b=2", CookieInput.normalize(raw))
    }

    @Test
    fun `мусор без пар отвергается`() {
        assertNull(CookieInput.normalize(""))
        assertNull(CookieInput.normalize("   "))
        assertNull(CookieInput.normalize("просто текст"))
        assertNull(CookieInput.normalize(null))
    }

    @Test
    fun `одна пара сохраняется`() {
        assertEquals("token=abcdef", CookieInput.normalize("token=abcdef;"))
    }
}
