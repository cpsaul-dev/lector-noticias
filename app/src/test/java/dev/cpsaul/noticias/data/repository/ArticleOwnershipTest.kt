package dev.cpsaul.noticias.data.repository

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleOwnershipTest {

    private fun article(id: String, feedId: String) = ArticleEntity(
        id = id, feedId = feedId, title = id, contentMarkdown = "x", url = "https://e.org/$id", publishedAt = 0L
    )

    @Test
    fun laMismaNoticiaEnDosFuentesQuedaUnaVezEnCadaUna() {
        val owners = mutableMapOf("n1" to "feed-a")
        val claimed = ArticleOwnership.claim(listOf(article("n1", "feed-b"), article("n2", "feed-b")), owners)

        assertEquals(listOf("feed-b~n1", "n2"), claimed.map { it.id })
        assertEquals(listOf("feed-b", "feed-b"), claimed.map { it.feedId })
        // La de la otra fuente no cambia de dueño.
        assertEquals("feed-a", owners["n1"])
    }

    @Test
    fun enUnaMismaSincronizacionLaSegundaFuenteNoPisaALaPrimera() {
        val owners = mutableMapOf<String, String>()
        val a = ArticleOwnership.claim(listOf(article("n1", "feed-a")), owners)
        val b = ArticleOwnership.claim(listOf(article("n1", "feed-b")), owners)
        assertEquals(listOf("n1"), a.map { it.id })
        assertEquals(listOf("feed-b~n1"), b.map { it.id })
    }

    @Test
    fun knownItemIds_daLosIdsDelFeedAunqueSeGuardaranConPrefijo() {
        val owners = mapOf("n1" to "feed-a", "feed-b~n1" to "feed-b", "n2" to "feed-b")
        assertEquals(setOf("n1", "n2"), ArticleOwnership.knownItemIds("feed-b", owners))
        assertEquals(setOf("n1"), ArticleOwnership.knownItemIds("feed-a", owners))
    }

    @Test
    fun losRepetidosDeLaMismaFuenteSeDescartan() {
        val owners = mutableMapOf<String, String>()
        val claimed = ArticleOwnership.claim(listOf(article("n1", "feed-a"), article("n1", "feed-a")), owners)
        assertEquals(1, claimed.size)
    }
}
