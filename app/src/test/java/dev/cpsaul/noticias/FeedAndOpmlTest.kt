package dev.cpsaul.noticias

import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.remote.FeedParser
import dev.cpsaul.noticias.data.remote.OpmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedAndOpmlTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesRss20FeedAndExtractsMarkdown() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>Noticias Ciencia</title>
                <item>
                  <title>Descubrimiento solar en Europa</title>
                  <link>https://example.org/solar</link>
                  <guid>solar-1</guid>
                  <pubDate>Mon, 09 Nov 2026 10:00:00 +0000</pubDate>
                  <description><![CDATA[<p>La energía solar alcanza un 62 % en Europa.</p><img src="https://example.org/img.jpg"/>]]></description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = FeedParser.parse(rss)
        assertEquals("Noticias Ciencia", parsed.title)
        assertEquals(1, parsed.items.size)
        assertEquals("https://example.org/img.jpg", parsed.items[0].imageUrl)

        val entities = FeedParser.toArticleEntities("f1", parsed.items)
        assertEquals(1, entities.size)
        assertTrue(entities[0].contentMarkdown.contains("62 %"))
    }

    @Test
    fun parsesAtom10Feed() {
        val atom = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom Tech</title>
              <entry>
                <id>urn:uuid:1234</id>
                <title>Android Material 3 Expressive</title>
                <link rel="alternate" href="https://example.org/m3"/>
                <updated>2026-11-10T12:00:00Z</updated>
                <author><name>Equipo Editorial</name></author>
                <summary>Guía completa de movimiento expresivo en Compose.</summary>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = FeedParser.parse(atom)
        assertEquals("Atom Tech", parsed.title)
        assertEquals(1, parsed.items.size)
        assertEquals("Equipo Editorial", parsed.items[0].author)
        assertEquals("https://example.org/m3", parsed.items[0].url)
    }

    @Test
    fun parsesJsonFeed11() {
        val jsonFeed = """
            {
              "version": "https://jsonfeed.org/version/1.1",
              "title": "Pulso JSON",
              "items": [
                {
                  "id": "jf-1",
                  "url": "https://example.org/jf-1",
                  "title": "Verificación abierta con ClaimReview",
                  "content_html": "<p>Catálogo local offline para combatir la desinformación.</p>",
                  "date_published": "2026-11-12T08:30:00Z",
                  "authors": [{"name": "Redacción"}]
                }
              ]
            }
        """.trimIndent()

        val parsed = FeedParser.parse(jsonFeed)
        assertEquals("Pulso JSON", parsed.title)
        assertEquals(1, parsed.items.size)
        assertEquals("Redacción", parsed.items[0].author)
    }

    @Test
    fun opmlRoundTripPreservesCategoriesAndUrls() {
        val original = listOf(
            FeedEntity("f1", "Ciencia UE", "https://example.org/ciencia.xml", "Ciencia", null, 0L),
            FeedEntity("f2", "Tech Libre", "https://example.org/tech.xml", "Tecnología", null, 0L)
        )
        val xml = OpmlParser.exportOpml(original)
        val imported = OpmlParser.importOpml(xml)
        assertEquals(2, imported.size)
        assertEquals("Ciencia", imported.first { it.url == "https://example.org/ciencia.xml" }.category)
        assertEquals("Tecnología", imported.first { it.url == "https://example.org/tech.xml" }.category)
    }

    @Test
    fun imageDiskCacheEvictsOldestWhenOverLimit() {
        val cache = ImageDiskCache(tempFolder.newFolder("imgs"), maxSizeBytes = 100L)
        cache.put("https://example.org/1.jpg", ByteArray(60) { 1 })
        Thread.sleep(15)
        cache.put("https://example.org/2.jpg", ByteArray(60) { 2 })

        assertNull(cache.get("https://example.org/1.jpg"))
        assertNotNull(cache.get("https://example.org/2.jpg"))
        assertTrue(cache.sizeBytes() <= 100L)

        cache.clear()
        assertEquals(0L, cache.sizeBytes())
    }

    @Test
    fun parsesRssWithNamespacesContentEncodedAndMediaThumbnail() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Medio Real</title>
                <item>
                  <title>Noticia con namespaces</title>
                  <link>https://example.org/noticia-1</link>
                  <dc:creator>Redacción Ciencia</dc:creator>
                  <media:thumbnail url="https://example.org/thumb.jpg"/>
                  <description>Resumen corto</description>
                  <content:encoded><![CDATA[<p>Cuerpo completo del artículo con mucho más detalle técnico y cifras verificables.</p>]]></content:encoded>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = FeedParser.parse(rss)
        assertEquals(1, parsed.items.size)
        assertEquals("Redacción Ciencia", parsed.items[0].author)
        assertEquals("https://example.org/thumb.jpg", parsed.items[0].imageUrl)
        assertTrue(parsed.items[0].contentHtml.contains("Cuerpo completo"))
    }

    @Test
    fun discoversRssFeedFromHtmlWebpageViaMockServer() = kotlinx.coroutines.runBlocking {
        val server = mockwebserver3.MockWebServer()
        server.enqueue(
            mockwebserver3.MockResponse.Builder()
                .code(200)
                .body("""<html><head><link rel="alternate" type="application/rss+xml" href="/rss.xml"/></head><body>Hola</body></html>""")
                .build()
        )
        server.enqueue(
            mockwebserver3.MockResponse.Builder()
                .code(200)
                .body(
                    """
                    <rss version="2.0"><channel><title>Diario Descubierto</title>
                    <item><title>Titular real</title><link>https://example.org/1</link><description>Texto real</description></item>
                    </channel></rss>
                    """.trimIndent()
                )
                .build()
        )
        server.start()
        try {
            val rssUrl = server.url("/rss.xml").toString()
            val fetcher = dev.cpsaul.noticias.data.remote.FeedNetworkFetcher()
            val result = fetcher.discoverFeed(server.url("/").toString())
            assertTrue("Expected Found, got $result", result is dev.cpsaul.noticias.data.remote.DiscoveredFeedResult.Found)
            val found = result as dev.cpsaul.noticias.data.remote.DiscoveredFeedResult.Found
            assertEquals(rssUrl, found.feedUrl)
            assertEquals("Diario Descubierto", found.feedTitle)
            assertEquals(1, found.parsedFeed.items.size)
        } finally {
            server.close()
        }
    }
}
