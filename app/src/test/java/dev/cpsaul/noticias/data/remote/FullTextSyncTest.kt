package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.repository.NewsRepository
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 1.42.0: el feed de El País trae uno o dos párrafos y «Seguir leyendo»; se daba por el artículo entero. */
@RunWith(RobolectricTestRunner::class)
class FullTextSyncTest {

    private val lead = "La entradilla de la noticia cuenta lo principal en unas pocas frases. ".repeat(6).trim()
    private val rest = (1..12).map { "Párrafo $it con el resto de la historia, los datos y las declaraciones de los protagonistas de la noticia." }
    private val fullPage = "<html><body><article><p>$lead</p>" + rest.joinToString("") { "<p>$it</p>" } + "</article></body></html>"
    private val feedExcerpt = "&lt;p&gt;$lead&lt;/p&gt;&lt;p&gt;&lt;a href=\"https://medio.local/n\"&gt;Seguir leyendo&lt;/a&gt;&lt;/p&gt;"

    private fun sync(description: String, page: String?): Pair<ArticleEntity, Int> = runBlocking {
        val server = MockWebServer()
        var pageRequests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/rss") {
                    return MockResponse.Builder().code(200).body(
                        "<rss version=\"2.0\"><channel><title>M</title><item><guid>1</guid><title>T</title><link>${server.url("/noticia")}</link>" +
                            "<enclosure url=\"${server.url("/f.jpg")}\" type=\"image/jpeg\"/>" +
                            "<description>$description</description></item></channel></rss>"
                    ).build()
                }
                if (request.url.encodedPath == "/noticia") {
                    pageRequests++
                    if (page != null) return MockResponse.Builder().code(200).body(page).build()
                }
                return MockResponse.Builder().code(404).build()
            }
        }
        server.start()
        try {
            val result = FeedNetworkFetcher().fetchFeed(FeedEntity("f", "M", server.url("/rss").toString(), "General", null, 0L), emptySet())
            result.newArticles.single() to pageRequests
        } finally {
            server.close()
        }
    }

    @Test
    fun aLongExcerptIsCompletedFromThePage() {
        val (article, _) = sync(feedExcerpt, fullPage)
        assertTrue(article.contentMarkdown.contains("Párrafo 12"))
        assertFalse(article.contentMarkdown.contains("Seguir leyendo"))
        assertFalse(article.isTruncated)
        assertFalse(NewsRepository.needsFullText(article))
    }

    @Test
    fun aCompleteFeedTextDoesNotAskForThePage() {
        val (article, requests) = sync((listOf(lead) + rest + rest).joinToString(" "), fullPage)
        assertEquals(0, requests)
        assertFalse(article.isTruncated)
    }

    @Test
    fun anExcerptIsMarkedWhenThePageFailsAndIsTriedAgainOnOpen() {
        val (article, _) = sync(feedExcerpt, null)
        assertTrue(article.contentMarkdown.startsWith(lead))
        assertTrue(article.isTruncated)
        assertTrue(NewsRepository.needsFullText(article))
    }

    @Test
    fun cutEndings() {
        listOf("Texto…", "Texto [...]", "Texto. Seguir leyendo", "Text. Weiterlesen »", "Text... Read more").forEach {
            assertTrue(it, FeedNetworkFetcher.endsCut(it))
        }
        assertFalse(FeedNetworkFetcher.endsCut("Y así terminó… la jornada."))
    }
}
