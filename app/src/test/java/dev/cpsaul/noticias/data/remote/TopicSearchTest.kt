package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.factcheck.VerifierWebSearch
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

/** Las dos búsquedas nuevas de la 2.9.0, con un internet de mentira: noticias del tema y verificadores. */
class TopicSearchTest {

    private val queries = mutableListOf<String>()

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

    private val terms = listOf("vivienda", "alquiler", "congreso")
    private val at = Instant.parse("2026-12-20T10:00:00Z").toEpochMilli()

    @Test
    fun historyKeepsOnlyOtherDaysAboutTheSameTopic() = runBlocking {
        val about = "El Gobierno presentó la ley de vivienda, que limita el alquiler en las ciudades con precios altos durante varios años."
        val rss = item("La ley de vivienda limita el alquiler", "https://a.es/oct", "2026-10-02", "a.es") +
            item("El Congreso vota la vivienda y el alquiler", "https://b.es/hoy", "2026-12-20", "b.es") +
            item("Vivienda y alquiler: el congreso de peluqueros", "https://c.es/pelu", "2026-09-01", "c.es") +
            item("El tiempo de mañana", "https://d.es/tiempo", "2026-11-01", "d.es")
        val found = WebNewsSearch(client(rss, mapOf("a.es" to page(about), "c.es" to page("Los peluqueros se reunieron en un hotel de la costa para hablar de tijeras y secadores nuevos."))))
            .findTopicHistory(terms, "es", at, nowMillis = at)
        // «c.es» pasa por el titular: que es de otro tema lo dice después la IA (mismo_tema).
        assertTrue(found.map { it.url }.toString(), found.any { it.url == "https://a.es/oct" })
        assertFalse(found.any { "b.es" in it.url || "d.es" in it.url })
        assertEquals(Instant.parse("2026-10-02T10:00:00Z").toEpochMilli(), found.first { "a.es" in it.url }.publishedAt)
        assertTrue(queries.toString(), queries.any { it == "vivienda alquiler congreso before:2026-12-20" })
        assertTrue(queries.any { it.endsWith("before:2026-11-20") })
    }

    @Test
    fun noNetworkIsAnErrorAndNotAnEmptyHistory() {
        val result = runCatching { runBlocking { WebNewsSearch(client(null, emptyMap())).findTopicHistory(terms, "es", at, at) } }
        assertTrue(result.exceptionOrNull() is IOException)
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
        val found = VerifierWebSearch(http, WebNewsSearch(http)).find(listOf("klimagesetz", "gasheizungen"), "de")
        assertEquals(setOf("https://correctiv.org/faktencheck/2026/12/01/klima/", "https://apa.at/faktencheck/klimagesetz-gas/"), found.map { it.reviewUrl }.toSet())
        assertEquals("Falsch", found.first { "correctiv" in it.reviewUrl }.ratingLabel)
        // Sin ClaimReview no hay veredicto.
        assertTrue(found.first { "apa.at" in it.reviewUrl }.ratingLabel in dev.cpsaul.noticias.data.factcheck.FactCheckMatch.NO_VERDICT_LABELS)
        assertTrue(queries.single().contains("site:correctiv.org OR"))
        assertFalse(queries.single().contains("maldita"))
    }

    @Test
    fun languagesWithoutVerifiersAreNotSearched() = runBlocking {
        val http = client("", emptyMap())
        assertTrue(VerifierWebSearch(http, WebNewsSearch(http)).find(terms, "fr").isEmpty())
        assertTrue(queries.isEmpty())
    }
}
