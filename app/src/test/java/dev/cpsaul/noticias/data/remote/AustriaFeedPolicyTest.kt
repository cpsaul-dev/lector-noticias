package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.FeedEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Test

class AustriaFeedPolicyTest {

    private fun feed(url: String, title: String = "X", category: String = "Austria") =
        FeedEntity(id = "id-$url", title = title, url = url, category = category, lastSyncedAt = 0L, etag = "e", lastModified = "m")

    @Test
    fun catalogo_usaSeccionesDePoliticaYNoLosGenerales() {
        val austria = FeedCatalog.curatedSources.filter { it.category == "Austria" }.map { it.url }
        assertTrue("https://www.derstandard.at/rss/inland" in austria)
        assertTrue("https://www.diepresse.com/rss/innenpolitik" in austria)
        assertTrue("https://kurier.at/politik/xml/rss" in austria)
        assertFalse("https://www.derstandard.at/rss" in austria)
        assertFalse("https://www.diepresse.com/rss/" in austria)
        assertFalse("https://kurier.at/xml/rss" in austria)
    }

    @Test
    fun migrated_pasaElGeneralGuardadoASuSeccionYConservaId() {
        val old = feed("https://www.derstandard.at/rss", title = "Der Standard")
        val m = AustriaFeedPolicy.migrated(old)!!
        assertEquals(old.id, m.id)
        assertEquals("https://www.derstandard.at/rss/inland", m.url)
        assertEquals("Der Standard · Inland", m.title)
        assertNull(m.etag)
        assertNull(m.lastModified)

        val renamed = AustriaFeedPolicy.migrated(feed("http://diepresse.com/rss", title = "Mi Presse"))!!
        assertEquals("https://www.diepresse.com/rss/innenpolitik", renamed.url)
        assertEquals("Mi Presse", renamed.title)

        assertNull(AustriaFeedPolicy.migrated(feed("https://rss.orf.at/news.xml")))
        assertNull(AustriaFeedPolicy.migrated(feed("https://kurier.at/politik/xml/rss")))
    }

    @Test
    fun isAustrian_porCategoriaODominio() {
        assertTrue(AustriaFeedPolicy.isAustrian(feed("https://example.com/rss")))
        assertTrue(AustriaFeedPolicy.isAustrian(feed("https://www.falter.at/rss", category = "General")))
        assertFalse(AustriaFeedPolicy.isAustrian(feed("https://www.eldiario.es/rss/", category = "Actualidad")))
        assertFalse(AustriaFeedPolicy.isAustrian(feed("https://www.ichkoche.at/rss/rezepte/1", category = "Recetas")))
    }

    @Test
    fun isSport_porSeccionDelFeedOPorUrl() {
        assertTrue(AustriaFeedPolicy.isSport("https://kurier.at/sport/fussball/rapid-gewinnt/403210000"))
        assertTrue(AustriaFeedPolicy.isSport("https://www.meinbezirk.at/margareten/c-sport/derby_a123"))
        assertTrue(AustriaFeedPolicy.isSport("https://sport.orf.at/stories/3123456/"))
        assertTrue(AustriaFeedPolicy.isSport("https://www.derstandard.at/story/1/x", listOf("Sport")))
        assertTrue(AustriaFeedPolicy.isSport("https://www.falter.at/a/1", listOf("Fußball")))

        assertFalse(AustriaFeedPolicy.isSport("https://kurier.at/politik/inland/teilhabekarte/403210271"))
        assertFalse(AustriaFeedPolicy.isSport("https://orf.at/stories/3450157/", listOf("Inland")))
        assertFalse(AustriaFeedPolicy.isSport("https://www.derstandard.at/story/3/sportministerin-budget", listOf("Inland")))
    }

    @Test
    fun parser_leeCategoriasDeRssRdfYAtom() {
        val rss = """
            <rss version="2.0"><channel><title>K</title>
              <item><title>Tor</title><link>https://x.at/a</link><category>Sport</category><category>Fußball</category></item>
            </channel></rss>
        """.trimIndent()
        assertEquals(listOf("Sport", "Fußball"), FeedParser.parse(rss).items.single().categories)

        val rdf = """
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns="http://purl.org/rss/1.0/">
              <channel rdf:about="https://orf.at/"><title>news.ORF.at</title></channel>
              <item rdf:about="https://orf.at/stories/1/"><title>Regierung</title><link>https://orf.at/stories/1/</link><dc:subject>Inland</dc:subject></item>
            </rdf:RDF>
        """.trimIndent()
        assertEquals(listOf("Inland"), FeedParser.parse(rdf).items.single().categories)

        val atom = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>A</title>
              <entry><title>Ski</title><id>1</id><link rel="alternate" href="https://x.at/s"/><category term="Wintersport"/></entry>
            </feed>
        """.trimIndent()
        val item = FeedParser.parse(atom).items.single()
        assertEquals(listOf("Wintersport"), item.categories)
        assertTrue(AustriaFeedPolicy.isSport(item))
    }

    @Test
    fun fetchFeed_descartaDeporteSoloEnFuentesAustriacas() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val rssUrl = server.url("/rss.xml").toString()
            val texto = "Texto completo suficiente para no requerir descarga adicional de HTML en esta prueba de red determinista y rápida."
            val rss = """
                <rss version="2.0"><channel><title>K</title>
                <item><guid>p1</guid><title>Regierung</title><link>https://kurier.at/politik/inland/a/1</link><description>$texto</description></item>
                <item><guid>s1</guid><title>Rapid</title><link>https://kurier.at/sport/fussball/a/2</link><description>$texto</description></item>
                <item><guid>s2</guid><title>Ski</title><link>https://x.example/a/3</link><category>Sport</category><description>$texto</description></item>
                </channel></rss>
            """.trimIndent()
            server.enqueue(MockResponse.Builder().code(200).body(rss).build())
            server.enqueue(MockResponse.Builder().code(200).body(rss).build())
            val fetcher = FeedNetworkFetcher()

            val austria = fetcher.fetchFeed(FeedEntity("f-at", "K", rssUrl, "Austria", null, 0L), emptySet(), fetchFullHtmlIfShort = false)
            assertEquals(listOf("Regierung"), austria.newArticles.map { it.title })

            val otra = fetcher.fetchFeed(FeedEntity("f-es", "K", rssUrl, "Actualidad", null, 0L), emptySet(), fetchFullHtmlIfShort = false)
            assertEquals(3, otra.newArticles.size)
        } finally {
            server.close()
        }
    }
}
