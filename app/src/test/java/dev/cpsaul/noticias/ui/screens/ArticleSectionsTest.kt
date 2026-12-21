package dev.cpsaul.noticias.ui.screens

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.33.0: las secciones de Artículos, hechas en una pasada fuera del hilo principal. */
class ArticleSectionsTest {
    private fun a(id: String, feed: String, url: String = "https://x.org/$id") =
        ArticleEntity(id = id, feedId = feed, title = id, contentMarkdown = "", url = url, publishedAt = 0L)

    @Test
    fun sectionsMatchTheOldPerPageFilters() {
        val articles = listOf(
            a("1", "at", url = "https://same.org/n"),
            a("2", "es", url = "https://same.org/n"),
            a("3", "es"),
            a("4", "at"),
            a("5", "none", url = ""),
            a("op", "es")
        )
        val categories = mapOf("at" to "Austria", "es" to "España")
        val opinion = setOf("op")

        val sections = buildArticleSections(articles, categories, opinion)

        // «Todas»: sin opinión y sin repetir la misma dirección.
        assertEquals(listOf("1", "3", "4", "5"), sections[null]!!.map { it.id })
        assertEquals(listOf("op"), sections[OPINION_SECTION]!!.map { it.id })
        // Cada categoría, estanca: sus fuentes, sin opinión y sin quitar duplicados de otras.
        assertEquals(listOf("1", "4"), sections["Austria"]!!.map { it.id })
        assertEquals(listOf("2", "3"), sections["España"]!!.map { it.id })
    }

    @Test
    fun emptyCategoryHasNoSection() {
        val sections = buildArticleSections(listOf(a("1", "at")), mapOf("at" to "Austria"), emptySet())
        assertEquals(null, sections["Vacía"])
        assertEquals(emptyList<ArticleEntity>(), sections[OPINION_SECTION])
    }
}
