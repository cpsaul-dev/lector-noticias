package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.ai.PlannedSearch
import dev.cpsaul.noticias.data.factcheck.VerifierWebSearch
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64

/** Las búsquedas de «Contrastar» y «Contexto» con un internet de mentira: otros medios, relacionadas y verificadores. */
class TopicSearchTest {

    private val queries: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    /** Enlace antiguo de Google News, que lleva dentro la dirección real. */
    private fun googleLink(url: String): String {
        val bytes = byteArrayOf(0x08, 0x13, 0x22, url.length.toByte()) + url.toByteArray() + byteArrayOf(0xd2.toByte(), 0x01, 0x00)
        return "https://news.google.com/rss/articles/" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun item(title: String, url: String, day: String, host: String) = """<item><title>$title - Medio</title><link>${googleLink(url)}</link>
        <pubDate>${DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.parse("${day}T10:00:00Z").atOffset(ZoneOffset.UTC))}</pubDate>
        <source url="https://$host">Medio</source></item>"""

    private fun client(rss: String?, pages: Map<String, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val body = if (url.host == "news.google.com") {
            queries += url.queryParameter("q").orEmpty()
            rss?.let { "<rss><channel>$it</channel></rss>" } ?: throw IOException("sin red")
        } else pages.entries.firstOrNull { it.key in url.toString() }?.value
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (body == null) 404 else 200).message("x")
            .body(body.orEmpty().toResponseBody("text/html; charset=utf-8".toMediaType())).build()
    }.build()

    private fun page(text: String, head: String = "") =
        "<html><head><title>t</title>$head</head><body><article>${(1..8).joinToString("") { "<p>$text Apartado $it del texto completo.</p>" }}</article></body></html>"

    private val at = Instant.parse("2026-12-20T10:00:00Z").toEpochMilli()
    private val open = ArticleEntity(
        id = "abierto", feedId = "f", title = "El Congreso aprueba la ley de vivienda", contentMarkdown = "x", url = "https://uno.es/a", publishedAt = at
    )
    private val searches = listOf(PlannedSearch("caseros contra ley vivienda", "es"), PlannedSearch("inquilinos ley vivienda", "es"))

    /** Lo que no comparte ni una palabra con el artículo también llega: si viene a cuento lo dice la IA. */
    @Test
    fun viewsAreNotFilteredByWordsOnlyByRepeats() = runBlocking {
        val rss = item("Los propietarios irán al Constitucional", "https://a.es/1", "2026-12-20", "a.es") +
            item("Otra pieza del mismo medio", "https://www.a.es/2", "2026-12-20", "www.a.es") +
            item("El Congreso aprueba la ley de vivienda", "https://copia.es/1", "2026-12-20", "copia.es") +
            item("Lo comentan en la red", "https://facebook.com/1", "2026-12-20", "facebook.com") +
            item("Nuestra propia sección", "https://uno.es/b", "2026-12-20", "uno.es") +
            item("Receta de lentejas", "https://b.es/1", "2026-12-20", "b.es") +
            item("Página que no abre", "https://c.es/1", "2026-12-20", "c.es")
        val text = page("Texto cualquiera de una página que se puede leer entera sin problemas.")
        val found = WebNewsSearch(client(rss, listOf("a.es", "copia.es", "facebook.com", "uno.es", "b.es").associateWith { text }))
            .findViews(searches, open, excludedDomains = setOf("uno.es"))
        assertEquals(listOf("https://a.es/1", "https://b.es/1"), found.map { it.url })
        assertEquals("Medio", found.first().author)
        // Cada búsqueda va dos veces: en los dos años anteriores, donde están los análisis, y en los días de la noticia.
        assertEquals(4, queries.size)
        assertEquals(2, queries.count { "after:2024-12-20 before:2026-12-20" in it })
    }

    @Test
    fun searchesGoToTheCountryTheAiAsksFor() {
        fun edition(language: String, country: String?) = WebNewsSearch.scopeFor(language, country).let { it.hl to it.gl }
        assertEquals("en-IN" to "IN", edition("en", "IN"))
        assertEquals("de" to "DE", edition("de", "DE"))
        // Sin edición de ese país en ese idioma, la de siempre.
        assertEquals("en-GB" to "GB", edition("en", "CN"))
        assertEquals("es" to "ES", edition("es", null))
    }

    @Test
    fun relatedNewsLooksBackAndKeepsHeadlinesWithoutPage() = runBlocking {
        val rss = item("El Gobierno presenta la ley", "https://a.es/oct", "2026-10-02", "a.es") + item("Los caseros protestan", "https://b.es/nov", "2026-11-11", "b.es") +
            item("Tercera noticia", "https://c.es/dic", "2026-12-01", "c.es")
        val found = WebNewsSearch(client(rss, mapOf("a.es" to page("Texto de la noticia de octubre, con todos sus detalles y sus protagonistas."))))
            .findRelated(searches, open, pages = 2, max = 3)
        assertEquals(listOf("El Gobierno presenta la ley", "Los caseros protestan", "Tercera noticia"), found.map { it.title })
        assertEquals("https://a.es/oct", found[0].url)
        assertTrue(found[0].contentMarkdown.isNotBlank())
        // Sin página queda el titular con el enlace de Google, que lleva al medio.
        assertTrue(found.drop(1).all { it.contentMarkdown.isEmpty() && it.url.startsWith("https://news.google.com/") })
        assertEquals(
            setOf("before:2026-12-20", "before:2026-11-20", "vivienda"), queries.map { it.substringAfterLast(' ') }.toSet()
        )
    }

    @Test
    fun noNetworkIsAnErrorAndNotAnEmptyAnswer() {
        val news = WebNewsSearch(client(null, emptyMap()))
        assertTrue(runCatching { runBlocking { news.findViews(searches, open, emptySet()) } }.exceptionOrNull() is IOException)
        assertTrue(runCatching { runBlocking { news.findRelated(searches, open, 2, 3) } }.exceptionOrNull() is IOException)
    }

    @Test
    fun germanVerifiersAreSearchedOnlyInsideTheirFactCheckSections() = runBlocking {
        val claim = """<script type="application/ld+json">{"@type":"ClaimReview","url":"https://correctiv.org/faktencheck/2026/12/01/klima/",
            "claimReviewed":"Das Klimagesetz verbietet Gasheizungen ab Januar","author":{"@type":"Organization","name":"CORRECTIV"},
            "reviewRating":{"@type":"Rating","alternateName":"Falsch"}}</script>"""
        val rss = item("Nein, das Klimagesetz verbietet keine Gasheizungen", "https://correctiv.org/faktencheck/2026/12/01/klima/", "2026-12-01", "correctiv.org") +
            item("Klimagesetz: unsere Recherche", "https://correctiv.org/aktuelles/2026/12/01/klima/", "2026-12-01", "correctiv.org") +
            item("Klimagesetz verbietet Gasheizungen", "https://apa.at/faktencheck/klimagesetz-gas/", "2026-12-02", "apa.at") +
            item("Klimagesetz Gasheizungen", "https://otro.at/a", "2026-12-02", "otro.at")
        val http = client(rss, mapOf("correctiv.org/faktencheck" to page("x", claim), "correctiv.org/aktuelles" to page("x"), "apa.at" to page("Text"), "otro.at" to page("x")))
        val found = VerifierWebSearch(http, WebNewsSearch(http)).find("klimagesetz gasheizungen", "de")
        assertEquals(setOf("https://correctiv.org/faktencheck/2026/12/01/klima/", "https://apa.at/faktencheck/klimagesetz-gas/"), found.map { it.reviewUrl }.toSet())
        assertEquals("Falsch", found.first { "correctiv" in it.reviewUrl }.ratingLabel)
        // Sin ClaimReview no hay veredicto.
        assertTrue(found.first { "apa.at" in it.reviewUrl }.ratingLabel in ClaimReviewEntry.NO_VERDICT_LABELS)
        assertTrue(queries.single().contains("site:correctiv.org OR"))
        assertFalse(queries.single().contains("maldita"))
    }

    @Test
    fun languagesWithoutVerifiersAreNotSearched() = runBlocking {
        val http = client("", emptyMap())
        assertTrue(VerifierWebSearch(http, WebNewsSearch(http)).find("ley vivienda", "fr").isEmpty())
        assertTrue(queries.isEmpty())
    }
}
