package dev.cpsaul.noticias.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.12.1: El Mundo manda sus páginas en ISO-8859-15 y las tildes salían como «�». */
class WebTextTest {
    private val text = "El corazón del comercio energético: Pérsico, Omán, élite, España"

    private fun page(head: String) = "<html><head>$head<title>x</title></head><body><p>$text</p></body></html>"

    @Test
    fun theHeaderCharsetIsUsed() {
        val html = page("")
        assertEquals(html, WebText.decode(html.toByteArray(charset("ISO-8859-15")), charset("ISO-8859-15")))
    }

    @Test
    fun theCharsetDeclaredInThePageIsUsed() {
        listOf(
            "<meta charset=\"iso-8859-15\">",
            "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=iso-8859-15\" />"
        ).forEach { head ->
            val html = page(head) + "€"
            assertEquals(html, WebText.decode(html.toByteArray(charset("ISO-8859-15"))))
        }
        val feed = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss><title>$text</title></rss>"
        assertEquals(feed, WebText.decode(feed.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun utf8WinsOverAWrongDeclaration() {
        val html = page("<meta charset=\"iso-8859-1\">")
        assertEquals(html, WebText.decode(html.toByteArray(), Charsets.ISO_8859_1))
    }

    @Test
    fun withoutAnyOrWithAFalseDeclarationAccentsStillRead() {
        val html = page("") + "“comillas” – raya"
        assertEquals(html, WebText.decode(html.toByteArray(charset("windows-1252"))))
        assertEquals(html, WebText.decode(html.toByteArray(charset("windows-1252")), Charsets.UTF_8))
    }

    @Test
    fun latin1IsReadAsBrowsersDo() {
        val html = page("") + "“comillas”"
        assertEquals(html, WebText.decode(html.toByteArray(charset("windows-1252")), Charsets.ISO_8859_1))
    }

    @Test
    fun aStrayByteDoesNotChangeAUtf8Page() {
        val decoded = WebText.decode(page("").toByteArray() + 0xE9.toByte() + " fin".toByteArray(), Charsets.UTF_8)
        assertTrue(decoded.contains(text))
        assertTrue(WebText.isBroken(decoded))
    }

    @Test
    fun aPageCutInTheMiddleOfACharacterIsStillUtf8() {
        val bytes = "$text ñ".toByteArray()
        val decoded = WebText.decode(bytes.copyOf(bytes.size - 1))
        assertEquals("$text ", decoded)
        assertFalse(WebText.isBroken(decoded))
    }
}
