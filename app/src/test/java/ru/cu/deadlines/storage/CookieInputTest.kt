package ru.cu.deadlines.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CookieInputTest {

    @Test
    fun `одно значение без имени принимается`() {
        // Пользователь копирует только значение из DevTools — имени и «=» быть не должно.
        assertEquals("bff.cookie=eyJhbGciOiJIUzI1NiJ9.abc", CookieInput.normalize("eyJhbGciOiJIUzI1NiJ9.abc"))
        assertEquals("bff.cookie=value.with=_padding==", CookieInput.normalize("  value.with=_padding==  "))
    }

    @Test
    fun `пара с именем приводится к bff cookie`() {
        assertEquals("bff.cookie=abc12345", CookieInput.normalize("bff.cookie=abc12345"))
        assertEquals("bff.cookie=abc12345", CookieInput.normalize("Cookie: BFF.COOKIE=abc12345; path=/"))
    }

    @Test
    fun `из полной строки берётся только нужная кука`() {
        val raw = "  session=abc123; bff.cookie=secretvalue; csrftoken=xyz; path=/ \n"
        assertEquals("bff.cookie=secretvalue", CookieInput.normalize(raw))
    }

    @Test
    fun `кавычки и переводы строк убираются`() {
        assertEquals("bff.cookie=abcdefgh", CookieInput.normalize("\"abcdefgh\""))
        assertEquals("bff.cookie=abcdefgh", CookieInput.normalize("Cookie: bff.cookie=abcdefgh\r\n"))
    }

    @Test
    fun `мусор отвергается`() {
        assertNull(CookieInput.normalize(""))
        assertNull(CookieInput.normalize("   "))
        assertNull(CookieInput.normalize("просто текст"))
        assertNull(CookieInput.normalize(null))
        assertNull(CookieInput.normalize("a=1; b=2"))
        assertNull(CookieInput.normalize("short"))
        assertNull(CookieInput.normalize("значение с пробелом"))
    }

    @Test
    fun `маска не показывает значение целиком`() {
        assertEquals("…cdef", CookieInput.mask("abcdef"))
        assertEquals("", CookieInput.mask(null))
    }
}
