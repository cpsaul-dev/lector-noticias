package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebNewsSearchTest {

    @Test
    fun googleRssGivesTitleWithoutOutletAndDomain() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>t</title>
            <item><title>El Gobierno aprueba los presupuestos - El País</title>
            <link>https://news.google.com/rss/articles/CBMiAU_yqLtest?oc=5</link>
            <pubDate>Mon, 07 Dec 2026 10:00:00 GMT</pubDate>
            <source url="https://elpais.com">El País</source></item>
            <item><title>Sin medio</title><link>https://news.google.com/rss/articles/x</link></item>
            </channel></rss>"""
        val hits = WebNewsSearch.parseRss(xml)
        assertEquals(1, hits.size)
        assertEquals("El Gobierno aprueba los presupuestos", hits[0].title)
        assertEquals("elpais.com", hits[0].domain)
        assertTrue(hits[0].publishedAt > 0)
        assertEquals("CBMiAU_yqLtest", WebNewsSearch.articleId(hits[0].link))
    }

    @Test
    fun legacyGoogleIdCarriesTheRealUrl() {
        assertEquals("https://elpais.com/espana/2026-12-08/a.html", WebNewsSearch.decodeLegacyId("CBMiK2h0dHBzOi8vZWxwYWlzLmNvbS9lc3BhbmEvMjAyNi0xMi0wOC9hLmh0bWzSAQA"))
        assertNull(WebNewsSearch.decodeLegacyId("CBMiAU_yqLtest"))
    }

    @Test
    fun batchResponseGivesTheRealUrl() {
        val body = ")]}'\n\n[[\"wrb.fr\",\"Fbv4je\",\"[\\\"garturlres\\\",\\\"https://elpais.com/a.html\\\",1]\",null,null,null,\"generic\"],[\"di\",10]]"
        assertEquals("https://elpais.com/a.html", WebNewsSearch.parseBatchResponse(body))
        assertEquals(null, WebNewsSearch.parseBatchResponse("nada"))
    }

    @Test
    fun signatureIsReadFromArticlePage() {
        val html = """<c-wiz><div jscontroller="x" data-n-a-sg="SIG123" data-n-a-ts="1765190000"></div></c-wiz>"""
        assertEquals("SIG123" to "1765190000", WebNewsSearch.signatureOf(html))
    }

    @Test
    fun googleLinksAreNotRealUrls() {
        assertNull(WebNewsSearch.realUrl("https://news.google.com/rss/articles/abc"))
        assertEquals("elpais.com", WebNewsSearch.domainOf("https://www.elpais.com/a"))
    }

    @Test
    fun keywordsDropStopWordsAndAccents() {
        assertEquals(listOf("gobierno", "aprueba", "presupuestos", "2027"), WebNewsSearch.keywords("El Gobierno aprueba los presupuestos de 2027"))
    }

    @Test
    fun sharesTopicNeedsHalfOfTheKeywords() {
        val keywords = WebNewsSearch.keywords("El Gobierno aprueba los presupuestos de 2027")
        val same = article("Luz verde a las cuentas", "El Consejo de Ministros aprobó ayer: el Gobierno aprueba los presupuestos.")
        val other = article("Receta de lentejas", "Las lentejas del Gobierno de la abuela.")
        assertTrue(WebNewsSearch.sharesTopic(keywords, same))
        assertFalse(WebNewsSearch.sharesTopic(keywords, other))
    }

    @Test
    fun webArticlesAreRecognised() {
        assertTrue(WebNewsSearch.isWebArticle(article("t", "c").copy(id = "web:abc")))
        assertFalse(WebNewsSearch.isWebArticle(article("t", "c")))
    }

    private fun article(title: String, body: String) = ArticleEntity(
        id = "a1", feedId = "f1", title = title, contentMarkdown = body, url = "https://example.com/a", publishedAt = 1L
    )
}
