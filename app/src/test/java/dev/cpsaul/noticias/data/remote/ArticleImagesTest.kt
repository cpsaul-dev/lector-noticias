package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Una noticia que tiene foto (en el feed o en su página) no se queda sin foto en Pulse. */
class ArticleImagesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun normalizeFixesProtocolRelativeAndRelativeUrls() {
        assertEquals("https://cdn.example.org/a.jpg", ImageUrls.normalize("//cdn.example.org/a.jpg"))
        assertEquals("https://example.org/img/a.jpg", ImageUrls.normalize("/img/a.jpg", "https://example.org/noticia/1"))
        assertEquals("https://example.org/a.jpg?w=1&h=2", ImageUrls.normalize(" https://example.org/a.jpg?w=1&amp;h=2 "))
        assertNull(ImageUrls.normalize("data:image/gif;base64,R0lGOD"))
        assertNull(ImageUrls.normalize("/img/a.jpg"))
        assertNull(ImageUrls.normalize(""))
    }

    @Test
    fun firstImageInHtmlReadsLazyImagesAndSkipsTrackingPixels() {
        val html = """
            <p><img src="https://stats.example.org/p.gif" width="1" height="1"></p>
            <img src="data:image/gif;base64,AAAA" data-src="https://example.org/foto.jpg">
        """.trimIndent()
        assertEquals("https://example.org/foto.jpg", ImageUrls.firstImageInHtml(html))
        val srcset = """<img srcset="https://e.org/s.jpg 320w, https://e.org/l.jpg 1024w">"""
        assertEquals("https://e.org/l.jpg", ImageUrls.firstImageInHtml(srcset))
    }

    @Test
    fun pageImageReadsOpenGraphAndTwitterCards() {
        val og = """<html><head><meta property="og:image" content="/fotos/portada.jpg"></head></html>"""
        assertEquals("https://diario.example/fotos/portada.jpg", ImageUrls.pageImage(og, "https://diario.example/n/1"))
        val tw = """<html><head><meta name="twitter:image" content="https://diario.example/tw.jpg"></head></html>"""
        assertEquals("https://diario.example/tw.jpg", ImageUrls.pageImage(tw, "https://diario.example/n/1"))
        assertNull(ImageUrls.pageImage("<html><head></head><body>sin foto</body></html>", "https://diario.example/n/1"))
    }

    @Test
    fun rssImagesInsideMediaGroupAndProtocolRelativeAreFound() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
              <channel><title>T</title>
                <item>
                  <guid>1</guid><title>En grupo</title><link>https://e.org/1</link>
                  <media:group>
                    <media:content url="https://e.org/video.mp4" type="video/mp4" />
                    <media:content url="//cdn.e.org/foto.jpg" medium="image" />
                  </media:group>
                </item>
                <item>
                  <guid>2</guid><title>Relativa</title><link>https://e.org/2</link>
                  <description><![CDATA[<img src="/fotos/dos.jpg"> Texto]]></description>
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val items = FeedParser.parse(rss, "T").items
        assertEquals("https://cdn.e.org/foto.jpg", items[0].imageUrl)
        assertEquals("https://e.org/fotos/dos.jpg", items[1].imageUrl)
    }

    @Test
    fun feedWithoutImageTakesThePagePhotoAndAFailedDownloadKeepsItsPath() = runBlocking {
        val bodies = ConcurrentHashMap<String, MockResponse>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                bodies[request.url.encodedPath] ?: MockResponse.Builder().code(404).build()
        }
        server.start()
        try {
            val page = server.url("/noticia").toString()
            val longText = "Texto largo de la noticia. ".repeat(20)
            bodies["/rss"] = MockResponse.Builder().code(200).body(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"><channel><title>Medio</title>
                  <item><guid>n1</guid><title>Sin foto en el feed</title><link>$page</link>
                    <description>$longText</description></item>
                </channel></rss>
                """.trimIndent()
            ).build()
            bodies["/noticia"] = MockResponse.Builder().code(200)
                .body("""<html><head><meta property="og:image" content="/foto.jpg"></head><body>$longText</body></html>""")
                .build()
            // La foto aún no está: la descarga falla en la sincronización.

            val cache = ImageDiskCache(tmp.newFolder("img"))
            val fetcher = FeedNetworkFetcher(imageDiskCache = cache)
            val feed = FeedEntity("f", "Medio", server.url("/rss").toString(), "General", null, 0L)
            val article = fetcher.fetchFeed(feed, emptySet()).newArticles.single()

            val photoUrl = server.url("/foto.jpg").toString()
            assertEquals(photoUrl, article.imageUrl)
            // La ruta se guarda aunque la descarga fallara, para pedirla otra vez al mostrarla
            assertNotNull(article.imageLocalPath)
            val path = article.imageLocalPath!!
            assertEquals(cache.fileForUrl(photoUrl).absolutePath, path)
            assertFalse(File(path).exists())

            // Ya hay foto: se recupera en la misma ruta
            bodies["/foto.jpg"] = MockResponse.Builder().code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(byteArrayOf(1, 2, 3, 4)))
                .build()
            assertEquals(path, fetcher.downloadImage(photoUrl))
            assertTrue(File(path).exists())
        } finally {
            server.close()
        }
    }
}
