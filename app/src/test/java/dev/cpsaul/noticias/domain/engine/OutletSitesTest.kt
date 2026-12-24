package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class OutletSitesTest {

    @Test
    fun laWebDelMedioSaleDeSusArticulosYNoDelFeed() {
        val bbc = List(8) { "https://www.bbc.com/mundo/articles/$it" } + "https://otra.example/x"
        assertEquals("https://www.bbc.com/", OutletSites.siteOfArticles(bbc))
        assertEquals("bbc.com", OutletSites.hostKey("https://www.bbc.com/mundo"))
    }

    @Test
    fun unAgregadorNoTomaLaWebDeUnArticuloCualquiera() {
        assertNull(OutletSites.siteOfArticles(listOf("https://a.example/1", "https://b.example/2", "https://c.example/3")))
        assertNull(OutletSites.siteOfArticles(emptyList()))
        val rss = """<rss><channel><title>Hacker News</title><atom:link href="https://hnrss.org/frontpage" rel="self"/>
            <link>https://news.ycombinator.com/</link><item><link>https://a.example/1</link></item></channel></rss>"""
        assertEquals("https://news.ycombinator.com/", OutletSites.siteOfFeed(rss))
        val atom = """<feed><link rel="self" href="https://x.example/feed"/><link rel="alternate" href="https://medio.example/"/></feed>"""
        assertEquals("https://medio.example/", OutletSites.siteOfFeed(atom))
        assertEquals("https://j.example/", OutletSites.siteOfFeed("""{"home_page_url":"https:\/\/j.example\/blog"}"""))
    }

    @Test
    fun primeroElIconoGrandeYNuncaUnSvg() {
        val html = """<head>
            <link rel="shortcut icon" href="/favicon-16.png" sizes="16x16">
            <link rel="icon" type="image/svg+xml" href="/logo.svg">
            <link rel="mask-icon" href="/mask.png">
            <link rel="icon" href="//cdn.example/i-192.png" sizes="192x192">
            <link rel="apple-touch-icon" href="/touch.png"></head>"""
        val list = OutletSites.iconCandidates(html, "https://www.medio.example/")
        assertEquals(
            listOf(
                "https://www.medio.example/touch.png",
                "https://cdn.example/i-192.png",
                "https://www.medio.example/apple-touch-icon.png",
                "https://www.medio.example/favicon-16.png",
                "https://www.medio.example/favicon.ico"
            ),
            list
        )
        assertFalse(list.any { it.endsWith(".svg") })
        assertEquals(2, OutletSites.iconCandidates(null, "https://medio.example/").size)
    }

    @Test
    fun laInicialSaltaElArticulo() {
        assertEquals("P", OutletSites.initial("El País"))
        assertEquals("S", OutletSites.initial("Der Standard"))
        assertEquals("Ö", OutletSites.initial("«österreich»"))
        assertEquals("E", OutletSites.initial("El"))
        assertEquals("", OutletSites.initial("  "))
    }

    @Test
    fun laAntiguedadSeDiceEnLaUnidadJusta() {
        val now = 1_000 * 86_400_000L
        val min = 60_000L
        assertEquals(ArticleAge.Unknown, ArticleAge.of(0, now))
        assertEquals(ArticleAge.Now, ArticleAge.of(now + min, now))
        assertEquals(ArticleAge.Minutes(59), ArticleAge.of(now - 59 * min, now))
        assertEquals(ArticleAge.Hours(1), ArticleAge.of(now - 60 * min, now))
        assertEquals(ArticleAge.Hours(23), ArticleAge.of(now - 24 * 60 * min + 1, now))
        assertEquals(ArticleAge.Days(1), ArticleAge.of(now - 24 * 60 * min, now))
        assertEquals(ArticleAge.Older, ArticleAge.of(now - 7 * 24 * 60 * min, now))
    }
}
