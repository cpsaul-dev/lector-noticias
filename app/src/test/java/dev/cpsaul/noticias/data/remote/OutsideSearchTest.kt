package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.ai.WebLink
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class OutsideSearchTest {

    private val paragraph = "En octubre se firmaron 42.100 hipotecas sobre viviendas, un 8 % más que en el mismo mes del año anterior, según el instituto. "
    private fun html(extra: String = "") =
        "<html><head><title>Hipotecas</title><meta property=\"article:published_time\" content=\"2026-12-12T10:00:00+01:00\">$extra</head>" +
            "<body><article>${(1..6).joinToString("") { "<p>$paragraph Apartado $it del informe.</p>" }}</article></body></html>"

    /** Un internet de mentira: cada dirección que contiene la clave responde con su texto; el resto, 404. */
    private fun search(vararg answers: Pair<String, String>): OutsideSearch {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            val body = answers.firstOrNull { it.first in url }?.second
            if (body == "IO") throw IOException("sin red")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 404 else 200).message("x")
                .body(body.orEmpty().toResponseBody("text/html; charset=utf-8".toMediaType())).build()
        }.build()
        return OutsideSearch(client)
    }

    @Test
    fun downloadsPagesInOrderAndDropsTheOnesThatDoNotOpen() = runBlocking {
        val pages = search("ine.es" to html(), "orf.at" to html()).download(
            listOf(WebLink("https://caida.es/x"), WebLink("https://www.ine.es/a"), WebLink("https://www.ine.es/b"), WebLink("https://orf.at/c")),
            excludedUrl = "https://elpais.com/n"
        )
        assertEquals(listOf("ine.es", "orf.at"), pages.map { it.outlet })
        assertTrue(pages[0].text.contains("42.100"))
        assertTrue(pages[0].publishedAt > 0L)
    }

    @Test
    fun theArticleItselfIsNotAnOutsideSource() = runBlocking {
        val pages = search("elpais.com" to html()).download(
            listOf(WebLink("https://www.elpais.com/n/?utm_source=openai")), excludedUrl = "https://elpais.com/n"
        )
        assertTrue(pages.isEmpty())
    }

    @Test
    fun paywalledAndShortPagesAreDropped() {
        val paid = html("<script type=\"application/ld+json\">{\"@type\":\"NewsArticle\",\"isAccessibleForFree\":false}</script>")
        assertNull(OutsideSearch.parsePage(paid, "https://a.es/x", ""))
        assertNull(OutsideSearch.parsePage("<html><body><p>Acepta las cookies.</p></body></html>", "https://a.es/x", ""))
    }

    @Test
    fun socialNetworksAndHomeNetworkAreNotUsed() {
        listOf("https://www.reddit.com/r/a", "https://x.com/a", "http://192.168.1.1/", "http://localhost/a", "http://router.local/", "http://[::1]/", "file:///a")
            .forEach { assertFalse(it, OutsideSearch.isUsable(it)) }
        assertTrue(OutsideSearch.isUsable("https://www.ine.es/a"))
        assertTrue(OutsideSearch.isUsable("https://netflix.com/a"))
    }

    @Test
    fun wikipediaIsReadFromItsApi() = runBlocking {
        val api = """{"query":{"pages":{"1":{"title":"Hipoteca","extract":"Una hipoteca es un derecho real que garantiza el cumplimiento de una obligación con un bien inmueble, casi siempre una vivienda.\n\n\n== Historia ==\nViene de Roma."}}}}"""
        val page = search("prop=extracts" to api).download(listOf(WebLink("https://es.wikipedia.org/wiki/Hipoteca")), "").single()
        assertEquals("Wikipedia", page.outlet)
        assertEquals("Hipoteca", page.title)
        assertFalse(page.text.contains("=="))
        assertTrue(page.text.contains("\n\nViene de Roma."))
    }

    @Test
    fun aiHubSearchMixesNewsAndWikipedia() = runBlocking {
        val rss = """<rss><channel><item><title>Suben las hipotecas - INE</title><link>https://news.google.com/rss/articles/abc</link>
            <source url="https://ine.es">INE</source></item></channel></rss>"""
        val wiki = """{"query":{"search":[{"title":"Hipoteca inversa"}]}}"""
        val links = search("news.google.com" to rss, "list=search" to wiki).find("¿Qué es una hipoteca?", "Plan de vivienda", "es", "es")
        assertEquals(listOf("https://news.google.com/rss/articles/abc", "https://es.wikipedia.org/wiki/Hipoteca_inversa"), links.map { it.url })
    }

    @Test
    fun oneSearchEngineDownIsNotAFailureButBothAre() = runBlocking {
        val wiki = """{"query":{"search":[{"title":"Hipoteca"}]}}"""
        assertEquals(1, search("news.google.com" to "IO", "wikipedia" to wiki).find("¿Qué es una hipoteca?", "t", "es", "es").size)
        try {
            search("news.google.com" to "IO", "wikipedia" to "IO").find("¿Qué es una hipoteca?", "t", "es", "es")
            fail("debía fallar")
        } catch (_: IOException) {
        }
    }

    @Test
    fun questionWithoutNamesBorrowsThemFromTheHeadline() {
        assertEquals("costo almeida madrid", WebNewsSearch.questionQuery("¿Y cuánto costó?", "El alcalde Almeida reabre Madrid"))
        assertEquals("christian stocker", WebNewsSearch.questionQuery("¿Quién es Christian Stocker?", "El alcalde Almeida reabre Madrid"))
    }
}
