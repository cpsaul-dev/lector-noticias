package dev.cpsaul.noticias.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPacksTest {

    @Test
    fun hayTresPaquetes_AustriaAlemaniaEspana() {
        assertEquals(listOf(FeedPacks.AUSTRIA, FeedPacks.GERMANY, FeedPacks.SPAIN), FeedPacks.all.map { it.id })
    }

    @Test
    fun cadaPaquete_variosMediosDistintosEnSuCategoriaYSinRepetir() {
        FeedPacks.all.forEach { pack ->
            val hosts = pack.sources.map { java.net.URI(it.url).host.removePrefix("www.") }
            assertTrue(pack.id, pack.sources.size >= 5)
            assertEquals(pack.id, pack.sources.map { it.url }.distinct().size, pack.sources.size)
            assertTrue(pack.id, hosts.distinct().size >= 5)
            assertTrue(pack.id, pack.sources.all { it.category == pack.category })
            assertTrue(pack.id, pack.sources.all { it.url.startsWith("https://") })
        }
    }

    @Test
    fun austria_soloSeccionesDePoliticaYCategoriaAustria() {
        val urls = FeedPacks.austria.sources.map { it.url }
        assertEquals(AustriaFeedPolicy.CATEGORY, FeedPacks.austria.category)
        assertTrue("https://www.derstandard.at/rss/inland" in urls)
        assertTrue(urls.none { AustriaFeedPolicy.sectionReplacements.containsKey(it.lowercase().removePrefix("https://").removePrefix("www.").trimEnd('/')) })
    }

    @Test
    fun missing_ignoraLasQueYaTienesAunqueCambieLaBarraOElWww() {
        val have = listOf("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada/", "http://eldiario.es/rss")
        val missing = FeedPacks.missing(FeedPacks.spain, have).map { it.title }
        assertTrue("El País" !in missing)
        assertTrue("elDiario.es" !in missing)
        assertEquals(FeedPacks.spain.sources.size - 2, missing.size)
    }
}
