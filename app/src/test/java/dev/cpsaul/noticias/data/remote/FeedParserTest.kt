package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.FeedEntity
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedParserTest {

    @Test
    fun isLikelyFeedContent_detectsRssAtomJsonAndRejectsHtml() {
        assertTrue(FeedParser.isLikelyFeedContent("<?xml version='1.0'?><rss version='2.0'><channel></channel></rss>"))
        assertTrue(FeedParser.isLikelyFeedContent("<feed xmlns='http://www.w3.org/2005/Atom'><title>Atom</title></feed>"))
        assertTrue(FeedParser.isLikelyFeedContent("""{"version":"https://jsonfeed.org/version/1.1","title":"JF","items":[]}"""))
        assertFalse(FeedParser.isLikelyFeedContent("<html><body><h1>Not a feed</h1></body></html>"))
        assertFalse(FeedParser.isLikelyFeedContent("   "))
    }

    @Test
    fun parseRss20_handlesCdataNamespacesEntitiesAndRfc822Dates() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Diario Técnico &amp; Ciencia</title>
                <item>
                  <guid>guid-101</guid>
                  <title><![CDATA[Avance en baterías & estado sólido]]></title>
                  <link>https://ejemplo.es/baterias</link>
                  <dc:creator>Laura Gómez</dc:creator>
                  <pubDate>Mon, 01 Dec 2026 09:30:00 +0100</pubDate>
                  <media:content url="https://ejemplo.es/img.jpg" medium="image" />
                  <content:encoded><![CDATA[<p>La densidad energética subió un 35 % en pruebas de laboratorio.</p>]]></content:encoded>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = FeedParser.parse(rss, fallbackFeedTitle = "Fallback")
        assertEquals("Diario Técnico & Ciencia", parsed.title)
        assertEquals(1, parsed.items.size)
        val item = parsed.items.first()
        assertEquals("Avance en baterías & estado sólido", item.title)
        assertEquals("https://ejemplo.es/baterias", item.url)
        assertEquals("Laura Gómez", item.author)
        assertEquals("https://ejemplo.es/img.jpg", item.imageUrl)
        assertTrue(item.contentHtml.contains("35 %"))
        assertTrue(item.publishedAt > 0L)
    }

    @Test
    fun parseAtom10_handlesIsoDatesAndAlternateLinks() {
        val atom = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>ORF Science</title>
              <entry>
                <id>tag:orf.at,2026:123</id>
                <title>Quantenforschung in Wien</title>
                <link rel="alternate" href="https://science.orf.at/stories/123/" />
                <author><name>Redaktion</name></author>
                <updated>2026-12-01T10:15:30Z</updated>
                <content type="html">&lt;p&gt;Neue Erkenntnisse aus der Universität Wien.&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = FeedParser.parse(atom)
        assertEquals("ORF Science", parsed.title)
        assertEquals(1, parsed.items.size)
        val item = parsed.items.first()
        assertEquals("Quantenforschung in Wien", item.title)
        assertEquals("https://science.orf.at/stories/123/", item.url)
        assertEquals("Redaktion", item.author)
        assertTrue(item.contentHtml.contains("Universität Wien"))

        val entities = FeedParser.toArticleEntities("feed-orf", parsed.items)
        assertEquals(1, entities.size)
        assertEquals("feed-orf", entities.first().feedId)
        assertTrue(entities.first().contentMarkdown.contains("Universität Wien"))
    }

    @Test
    fun parseJsonFeed11_parsesItemsAndFallbackTitle() {
        val json = """
            {
              "version": "https://jsonfeed.org/version/1.1",
              "title": "Pulso JSON",
              "items": [
                {
                  "id": "jf-1",
                  "url": "https://pulso.dev/1",
                  "title": "Lanzamiento Local-First",
                  "content_html": "<p>Arquitectura sin nube obligatoria.</p>",
                  "date_published": "2026-12-01T08:00:00Z",
                  "image": "https://pulso.dev/cover.png",
                  "authors": [{"name": "Equipo Pulso"}]
                }
              ]
            }
        """.trimIndent()

        val parsed = FeedParser.parse(json)
        assertEquals("Pulso JSON", parsed.title)
        assertEquals(1, parsed.items.size)
        assertEquals("Lanzamiento Local-First", parsed.items.first().title)
        assertEquals("https://pulso.dev/cover.png", parsed.items.first().imageUrl)
        assertEquals("Equipo Pulso", parsed.items.first().author)
    }

    @Test
    fun discoverFeedLinksFromHtml_extractsRssAtomAndJsonLinks() {
        val html = """
            <html>
              <head>
                <link rel="alternate" type="application/rss+xml" href="/rss.xml" />
                <link rel="alternate" type="application/atom+xml; charset=utf-8" href="https://medio.at/atom.xml" />
                <link rel="stylesheet" href="/app.css" />
              </head>
            </html>
        """.trimIndent()

        val links = FeedParser.discoverFeedLinksFromHtml(html, "https://medio.at/news")
        assertEquals(listOf("https://medio.at/rss.xml", "https://medio.at/atom.xml"), links)
    }

    @Test
    fun opmlParser_roundTripPreservesCategoriesAndFeeds() {
        val feeds = listOf(
            FeedEntity("f1", "El País", "https://elpais.com/rss", "España", null, 0L),
            FeedEntity("f2", "Der Standard", "https://derstandard.at/rss", "Austria", null, 0L)
        )
        val opml = OpmlParser.exportOpml(feeds, "Test OPML")
        val imported = OpmlParser.importOpml(opml)
        assertEquals(2, imported.size)
        assertEquals("España", imported.first { it.url == "https://elpais.com/rss" }.category)
        assertEquals("Austria", imported.first { it.url == "https://derstandard.at/rss" }.category)
    }

    @Test
    fun feedNetworkFetcher_discoversFeedFromHtmlAndFetchesArticles() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val pageUrl = server.url("/").toString()
            val rssUrl = server.url("/feed.xml").toString()
            val rssBody = """
                <rss version="2.0"><channel><title>Mock Medio</title>
                <item><guid>m1</guid><title>Noticia Mock</title><link>https://mock.local/1</link>
                <description>Texto completo suficiente para no requerir descarga adicional de HTML en esta prueba de red determinista y rápida.</description>
                </item></channel></rss>
            """.trimIndent()
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""<html><head><link rel="alternate" type="application/rss+xml" href="$rssUrl"/></head><body>Home</body></html>""")
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(200).body(rssBody).build())
            server.enqueue(MockResponse.Builder().code(200).body(rssBody).build())

            val fetcher = FeedNetworkFetcher()
            val discovered = fetcher.discoverFeed(pageUrl)
            assertTrue(discovered is DiscoveredFeedResult.Found)
            val found = discovered as DiscoveredFeedResult.Found
            assertEquals("Mock Medio", found.feedTitle)

            val sync = fetcher.fetchFeed(
                feed = FeedEntity("f-mock", "", found.feedUrl, "General", null, 0L),
                existingArticleIds = emptySet(),
                fetchFullHtmlIfShort = false
            )
            assertNotNull(sync.newArticles.firstOrNull())
            assertEquals("Noticia Mock", sync.newArticles.first().title)
        } finally {
            server.close()
        }
    }

    @Test
    fun feedNetworkFetcher_handles304NotModifiedAndBackoffOn429() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val rssUrl = server.url("/rss.xml").toString()
            server.enqueue(
                MockResponse.Builder()
                    .code(304)
                    .addHeader("ETag", "\"v2\"")
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(429).build())

            val fetcher = FeedNetworkFetcher()
            val feedWithEtag = FeedEntity(
                id = "f-304",
                title = "ORF",
                url = rssUrl,
                category = "Austria",
                lastSyncedAt = 1_000L,
                etag = "\"v1\""
            )
            val notModifiedSync = fetcher.fetchFeed(feedWithEtag, emptySet(), nowMs = 5_000L)
            assertTrue(notModifiedSync.newArticles.isEmpty())
            assertEquals("\"v2\"", notModifiedSync.feed.etag)
            assertEquals(0, notModifiedSync.feed.consecutiveFailures)

            val rateLimitedSync = fetcher.fetchFeed(notModifiedSync.feed, emptySet(), nowMs = 10_000L)
            assertEquals(1, rateLimitedSync.feed.consecutiveFailures)
            assertTrue(rateLimitedSync.feed.backoffUntil > 10_000L)
            assertNotNull(rateLimitedSync.error)

            // Backoff active: skips network call cleanly
            val skipped = fetcher.fetchFeed(rateLimitedSync.feed, emptySet(), nowMs = 15_000L)
            assertTrue(skipped.newArticles.isEmpty())
            assertEquals(null, skipped.error)
        } finally {
            server.close()
        }
    }
}
