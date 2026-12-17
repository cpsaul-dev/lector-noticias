package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** La Portada de la app y el resumen diario eligen las mismas noticias (1.21.1). */
class PortadaSelectionTest {
    private fun article(id: String, feedId: String, url: String, title: String = "Titular $id") =
        ArticleEntity(id = id, feedId = feedId, title = title, contentMarkdown = "", url = url, publishedAt = 0L)

    @Test
    fun opinionAndRecipesStayOutOfThePortada() {
        val articles = listOf(
            article("n1", "elpais", "https://elpais.com/espana/2026-12-17/noticia.html"),
            article("o1", "elpais", "https://elpais.com/opinion/2026-12-17/columna.html"),
            article("o2", "standard", "https://www.derstandard.at/story/1/x", title = "Kommentar: Die Regierung irrt"),
            article("r1", "recetas", "https://recetas.example/opinion/tarta.html"),
            article("n2", "standard", "https://www.derstandard.at/story/2/y")
        )

        val split = PortadaSelection.split(articles, recipeFeedIds = setOf("recetas"))

        assertEquals(listOf("n1", "n2"), split.news.map { it.id })
        // Una receta no cuenta como opinión aunque su dirección lo parezca.
        assertEquals(setOf("o1", "o2"), split.opinionIds)
    }
}
