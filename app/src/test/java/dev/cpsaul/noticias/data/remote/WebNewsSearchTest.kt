package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebNewsSearchTest {

    @Test
    fun bingClickLinkResolvesToRealArticle() {
        val link = "https://www.bing.com/news/apiclick.aspx?ref=FexRss&aid=&tid=X&url=https%3a%2f%2fwww.elpais.com%2fespana%2f2026-12-08%2fnoticia.html&c=1"
        assertEquals("https://www.elpais.com/espana/2026-12-08/noticia.html", WebNewsSearch.realUrl(link))
        assertEquals("elpais.com", WebNewsSearch.domainOf(WebNewsSearch.realUrl(link)!!))
    }

    @Test
    fun bingLinkWithoutTargetIsDropped() {
        assertNull(WebNewsSearch.realUrl("https://www.bing.com/news/search?q=algo"))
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
