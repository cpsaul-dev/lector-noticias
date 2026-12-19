package dev.cpsaul.noticias.data.local

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.26.0: las listas traen el cuerpo recortado y se sabe cuándo hay que pedir el entero. */
class ArticleBodiesTest {

    private fun article(id: String, body: String) = ArticleEntity(
        id = id, feedId = "f", title = "T", contentMarkdown = body, url = "https://example.org/$id", publishedAt = 0L
    )

    @After
    fun tearDown() = ArticleBodies.reset()

    @Test
    fun unCuerpoRecortadoSeMarcaYElEnteroNo() {
        val full = "palabra ".repeat(1_000) // 8.000 caracteres
        val listed = article("a", full.take(ArticleBodies.LIST_CHARS))
        val short = article("b", "corto")
        ArticleBodies.record(
            listOf(ArticleListRow(listed, full.length), ArticleListRow(short, 5))
        )
        assertTrue(ArticleBodies.isPartial(listed))
        assertFalse(ArticleBodies.isPartial(listed.copy(contentMarkdown = full)))
        assertFalse(ArticleBodies.isPartial(short))
        assertEquals(full.length, ArticleBodies.fullLength(listed))
        assertEquals(4f, ArticleBodies.lengthFactor(listed), 0.01f)
    }

    @Test
    fun sinCargaDeListaNadaEstaRecortado() {
        assertFalse(ArticleBodies.isPartial(article("x", "a".repeat(5_000))))
        assertEquals(1f, ArticleBodies.lengthFactor(article("x", "a")), 0f)
    }
}
