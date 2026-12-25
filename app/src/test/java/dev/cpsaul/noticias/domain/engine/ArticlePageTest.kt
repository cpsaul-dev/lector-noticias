package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 1.42.0: páginas que pintan parte del texto con JavaScript y salían cortadas. */
@RunWith(RobolectricTestRunner::class)
class ArticlePageTest {

    private fun paragraph(n: Int) =
        "Párrafo $n de la noticia, con texto suficiente para que cuente como un párrafo de verdad y no como " +
            "un pie de foto ni un botón de la web del medio."

    private fun page(jsonLd: String, body: String) =
        """<html><head><script type="application/ld+json">$jsonLd</script></head><body>$body</body></html>"""

    private val full = (1..8).joinToString("\\n") { paragraph(it) }
    private val shortBody = "<article><h1>Titular</h1><p>${paragraph(1)}</p><div id=\"rest\"></div></article>"

    @Test
    fun usesTheStructuredTextWhenTheHtmlIsCut() {
        val page = ArticlePage.extract(page("""{"@type":"NewsArticle","isAccessibleForFree":true,"articleBody":"$full"}""", shortBody))
        assertFalse(page.subscribersOnly)
        assertEquals((1..8).joinToString("\n\n") { paragraph(it) }, page.markdown)
    }

    @Test
    fun findsTheArticleInsideGraphAndTypeLists() {
        val json = """{"@graph":[{"@type":"WebPage"},{"@type":["NewsArticle","Article"],"articleBody":"$full"}]}"""
        assertTrue(ArticlePage.extract(page(json, shortBody)).markdown.contains("Párrafo 8"))
    }

    @Test
    fun subscriberArticlesStayAsTheWebShowsThem() {
        for (flag in listOf("false", "\"False\"", "\"http://schema.org/False\"")) {
            val page = ArticlePage.extract(page("""{"@type":"NewsArticle","isAccessibleForFree":$flag,"articleBody":"$full"}""", shortBody))
            assertTrue(flag, page.subscribersOnly)
            assertFalse(flag, page.markdown.contains("Párrafo 8"))
        }
    }

    @Test
    fun keepsTheHtmlWithItsHeadingsWhenItIsComplete() {
        val html = "<article><h2>Un ladillo</h2>" + (1..8).joinToString("") { "<p>${paragraph(it)}</p>" } + "</article>"
        val page = ArticlePage.extract(page("""{"@type":"NewsArticle","articleBody":"$full"}""", html))
        assertTrue(page.markdown.startsWith("## Un ladillo"))
    }

    @Test
    fun runningTextIsSplitIntoParagraphs() {
        val running = (1..8).joinToString(" ") { paragraph(it) }
        val page = ArticlePage.extract(page("""{"@type":"NewsArticle","articleBody":"$running"}""", shortBody))
        assertTrue(page.markdown.split("\n\n").size in 2..4)
        assertEquals(running, page.markdown.replace("\n\n", " "))
    }

    @Test
    fun brokenStructuredDataIsIgnored() {
        assertTrue(ArticlePage.extract(page("{no es json", shortBody)).markdown.contains("Párrafo 1"))
    }

    @Test
    fun theCardOfAnotherStoryIsNotTheArticle() {
        val html = "<body><article class=\"card\"><p>Otra noticia.</p></article><article>" +
            (1..5).joinToString("") { "<p>${paragraph(it)}</p>" } + "</article></body>"
        val markdown = ReadabilityMarkdownExtractor.htmlToMarkdown(html)
        assertTrue(markdown.contains("Párrafo 5"))
        assertFalse(markdown.contains("Otra noticia"))
    }

    @Test
    fun articleTextInsideAnOddlyNamedBoxIsKept() {
        val teasers = (1..60).joinToString("") { "<li>Titular número $it de otra noticia de la portada del medio</li>" }
        val html = "<body><main><div class=\"paywall-content\">" + (1..5).joinToString("") { "<p>${paragraph(it)}</p>" } +
            "</div><ul>$teasers</ul></main></body>"
        assertTrue(ReadabilityMarkdownExtractor.htmlToMarkdown(html).contains("Párrafo 5"))
    }
}
