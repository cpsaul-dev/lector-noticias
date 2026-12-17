package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class StoryThreadsTest {

    private val day = 24L * 60 * 60 * 1000
    private val t0 = 1_765_000_000_000L

    private fun art(id: String, host: String, title: String, at: Long, body: String = title) = ArticleEntity(
        id = id,
        feedId = "feed-$host",
        title = title,
        contentMarkdown = body,
        url = "https://www.$host/noticia/$id",
        publishedAt = at
    )

    private val outletOf: (ArticleEntity) -> String = { it.url.substringAfter("www.").substringBefore('/') }

    private val current = art("a1", "elpais.com", "El Gobierno aprueba la reforma de las pensiones en el Consejo de Ministros", t0)
    private val sameDayOther = art("b1", "elmundo.es", "El Consejo de Ministros aprueba la reforma de las pensiones del Gobierno", t0 + 3_600_000)
    private val sameDayThird = art("c1", "abc.es", "Reforma de las pensiones: el Gobierno la aprueba en el Consejo de Ministros", t0 - 7_200_000)
    private val earlier = art("a0", "eldiario.es", "El Gobierno presentará la reforma de las pensiones al Consejo de Ministros", t0 - 3 * day)
    private val later = art("b2", "elmundo.es", "El Gobierno publica en el BOE la reforma de las pensiones aprobada en el Consejo de Ministros", t0 + 2 * day)
    private val unrelated = art("z1", "elmundo.es", "El Real Madrid gana la final de la Copa en Sevilla", t0)
    private val tooOld = art("z2", "abc.es", "El Gobierno aprueba la reforma de las pensiones en el Consejo de Ministros", t0 - 40 * day)

    private val all = listOf(current, sameDayOther, sameDayThird, earlier, later, unrelated, tooOld)

    @Test
    fun cobertura_unArticuloPorMedioYElAbiertoPrimero() {
        val ctx = StoryThreads.contextFor(current, all, outletOf, zone = ZoneOffset.UTC)
        assertEquals("a1", ctx.coverage.first().id)
        val outlets = ctx.coverage.map(outletOf)
        assertEquals(outlets.distinct(), outlets)
        assertTrue("b1" in ctx.coverage.map { it.id })
        assertTrue("c1" in ctx.coverage.map { it.id })
        // Lo de hace tres días no es «estos días»
        assertFalse("a0" in ctx.coverage.map { it.id })
        assertFalse("z1" in ctx.coverage.map { it.id })
    }

    @Test
    fun cronologia_deLaMasAntiguaALaMasNuevaYSinLoQueQuedaFueraDeLaVentana() {
        val ctx = StoryThreads.contextFor(current, all, outletOf, zone = ZoneOffset.UTC)
        val ids = ctx.chronology.map { it.id }
        assertEquals("a0", ids.first())
        assertEquals("b2", ids.last())
        assertTrue("a1" in ids)
        assertFalse("z1" in ids)
        assertFalse("z2" in ids)
        assertEquals(ctx.chronology.sortedBy { it.publishedAt }, ctx.chronology)
    }

    @Test
    fun cronologia_comoMuchoDosPorDia() {
        val ctx = StoryThreads.contextFor(current, all, outletOf, zone = ZoneOffset.UTC)
        val perDay = ctx.chronology.groupBy { it.publishedAt / day }
        assertTrue(perDay.values.all { it.size <= StoryThreads.MAX_PER_DAY })
    }

    @Test
    fun sinOtrosMedios_noHayCoberturaYUnSoloDia_noHayCronologia() {
        val ctx = StoryThreads.contextFor(current, listOf(current, unrelated), outletOf, zone = ZoneOffset.UTC)
        assertTrue(ctx.coverage.isEmpty())
        assertTrue(ctx.chronology.isEmpty())
    }

    @Test
    fun excluidos_noEntran() {
        val ctx = StoryThreads.contextFor(current, all, outletOf, excludeIds = setOf("b1"), zone = ZoneOffset.UTC)
        assertFalse("b1" in ctx.coverage.map { it.id })
        assertFalse("b1" in ctx.chronology.map { it.id })
    }

    @Test
    fun mismoEnlace_noSeRepite() {
        val copy = current.copy(id = "feed2~a1", feedId = "feed-otra")
        val related = StoryThreads.relatedTo(current, all + copy)
        assertFalse(related.any { it.url == current.url })
    }
}
