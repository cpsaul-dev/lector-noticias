package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.ai.SourceContrastBuilder
import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P4 (1.8.0): el contraste busca en tres ámbitos, enseña país e idioma y no deja que uno lo llene. */
class WebScopesTest {

    @Test
    fun threeScopesPerLanguageWithOneForeign() {
        val de = WebNewsSearch.scopesFor("de")
        assertEquals(listOf("AT", "DE", "GB"), de.map { it.gl })
        assertEquals(listOf(false, false, true), de.map { it.foreign })
        assertEquals(listOf("ES", "MX", "GB"), WebNewsSearch.scopesFor("es").map { it.gl })
        assertEquals(listOf("GB", "US", "ES"), WebNewsSearch.scopesFor("en").map { it.gl })
        WebNewsSearch.scopesFor("es").forEach { assertTrue(it.hl.isNotBlank()) }
    }

    @Test
    fun namesFromTheHeadlineSkipTheFirstWord() {
        assertEquals(listOf("sanchez", "feijoo"), WebNewsSearch.names("El Gobierno de Sánchez y Feijóo pactan"). filter { it != "gobierno" })
        assertTrue(WebNewsSearch.names("la bolsa sube").isEmpty())
    }

    @Test
    fun foreignArticleMustShareTwoNames() {
        val names = listOf("sanchez", "feijoo")
        assertTrue(WebNewsSearch.sharesNames(names, article("web:GB:en:1", "Sánchez meets Feijóo", "Spain's Sánchez and Feijóo agreed…")))
        assertFalse(WebNewsSearch.sharesNames(names, article("web:GB:en:2", "Sánchez visits Paris", "Sánchez said…")))
        assertFalse(WebNewsSearch.sharesNames(listOf("sanchez"), article("web:GB:en:3", "Sánchez", "Sánchez")))
    }

    @Test
    fun scopeIsReadFromTheWebId() {
        assertEquals("AT" to "de", WebNewsSearch.scopeOf(article("web:AT:de:abc", "t", "b")))
        assertNull(WebNewsSearch.scopeOf(article("local-1", "t", "b")))
    }

    @Test
    fun contrastAlternatesLocalAndEachCountry() {
        val current = article("cur", "t", "b", "https://elpais.com/a")
        val local = (1..4).map { article("l$it", "t", "b", "https://local$it.es/a", published = 10L + it) }
        val gb = (1..2).map { article("web:GB:en:$it", "t", "b", "https://gb$it.co.uk/a") }
        val mx = listOf(article("web:MX:es:1", "t", "b", "https://mx1.com.mx/a"))
        val picked = SourceContrastBuilder.selectSources(current, local + gb + mx) { it.id }
        assertEquals(SourceContrastBuilder.MAX_SOURCES, picked.size)
        assertEquals("cur", picked.first().article.id)
        val countries = picked.mapNotNull { WebNewsSearch.scopeOf(it.article)?.first }.toSet()
        assertEquals(setOf("GB", "MX"), countries)
    }

    @Test
    fun noForeignOutletsIsFlagged() {
        val base = SourceContrast(points = emptyList(), entries = emptyList(), missing = null)
        assertTrue(base.copy(webCountries = listOf("ES"), homeCountry = "ES").noForeignOutlets)
        assertFalse(base.copy(webCountries = listOf("ES", "GB"), homeCountry = "ES").noForeignOutlets)
        assertFalse(base.copy(webFailed = true, homeCountry = "ES").noForeignOutlets)
    }

    private fun article(id: String, title: String, body: String, url: String = "https://example.org/$id", published: Long = 0L) =
        ArticleEntity(id = id, feedId = "f", title = title, contentMarkdown = body, url = url, publishedAt = published)
}
