package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedProminenceStore
import dev.cpsaul.noticias.data.remote.FeedParser
import dev.cpsaul.noticias.data.remote.ParsedFeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Lo que destaca cada medio (1.31.0): solo el orden real del feed, y solo si no sigue la fecha. */
class FeedProminenceTest {

    private val hour = 3_600_000L
    private val now = 1_766_300_000_000L

    private fun item(id: String, hoursAgo: Long, updatedHoursAgo: Long? = null, dateKnown: Boolean = true) =
        ParsedFeedItem(
            id = id, title = "Titular $id", url = "https://medio.example/$id", author = null,
            contentHtml = "", imageUrl = null, publishedAt = now - hoursAgo * hour,
            dateKnown = dateKnown, updatedAt = updatedHoursAgo?.let { now - it * hour }
        )

    /** Como la portada de El Mundo o BBC Mundo: arriba una de hace 5 h, luego otras más nuevas. */
    private val editorial = listOf(
        item("e0", 5), item("e1", 1), item("e2", 8), item("e3", 2), item("e4", 3),
        item("e5", 12), item("e6", 4), item("e7", 6), item("e8", 7), item("e9", 9)
    )

    /** Como ORF, Xataka o ABC: de la más nueva a la más vieja. */
    private val chronological = (0 until 10).map { item("c$it", it.toLong()) }

    @Test
    fun aFeedInDateOrderGivesNoSignal() {
        assertEquals(emptyList<String>(), FeedProminence.editorialTop(chronological))
    }

    @Test
    fun anEditorialFeedGivesItsTopItemsInOrder() {
        assertEquals(listOf("e0", "e1", "e2", "e3", "e4", "e5"), FeedProminence.editorialTop(editorial))
    }

    @Test
    fun oneCorrectedItemDoesNotMakeAFeedEditorial() {
        // Como tagesschau Inland (2 %): una entrada corregida fuera de sitio no es un orden editorial.
        val almost = (0 until 20).map { item("c$it", it.toLong()) }.toMutableList().apply { add(3, item("tarde", 6)) }
        assertTrue(FeedProminence.outOfOrderShare(almost.map { it.publishedAt }) < FeedProminence.MIN_OUT_OF_ORDER_SHARE)
        assertEquals(emptyList<String>(), FeedProminence.editorialTop(almost))
    }

    @Test
    fun aFeedOrderedByLastUpdateGivesNoSignal() {
        // Fuera de orden por la fecha de publicación, pero en orden por la de actualización.
        val byUpdate = editorial.mapIndexed { i, it -> it.copy(updatedAt = now - i * hour) }
        assertEquals(emptyList<String>(), FeedProminence.editorialTop(byUpdate))
    }

    @Test
    fun missingDatesOrTooFewItemsGiveNoSignal() {
        val undated = editorial.mapIndexed { i, it -> if (i == 4) it.copy(dateKnown = false) else it }
        assertEquals(emptyList<String>(), FeedProminence.editorialTop(undated))
        assertEquals(emptyList<String>(), FeedProminence.editorialTop(editorial.take(FeedProminence.MIN_DATED_ITEMS - 1)))
    }

    @Test
    fun bonusIsModerateAndFallsWithRank() {
        val first = FeedProminence.bonusForRank(0)
        assertTrue(first > FeedProminence.bonusForRank(1))
        assertTrue(FeedProminence.bonusForRank(2) > FeedProminence.bonusForRank(3))
        assertEquals(0L, FeedProminence.bonusForRank(FeedProminence.TOP_ITEMS))
        assertEquals(0L, FeedProminence.bonusForRank(null))
        // Nunca más que dos medios más contando la misma historia.
        assertTrue(first <= 2 * BriefingStoryBuilder.EXTRA_SOURCE_BONUS)
    }

    @Test
    fun parserTellsMissingDatesAndReadsModified() {
        val rss = """
            <rss version="2.0" xmlns:dc="http://purl.org/dc/elements/1.1/"><channel><title>M</title>
            <item><title>Con fecha</title><link>https://m.example/1</link><pubDate>Sun, 20 Dec 2026 10:00:00 +0100</pubDate><modified>2026-12-20T12:00:00+01:00</modified></item>
            <item><title>Sin fecha</title><link>https://m.example/2</link></item>
            </channel></rss>
        """.trimIndent()
        val items = FeedParser.parse(rss).items
        assertTrue(items[0].dateKnown)
        assertEquals(java.time.Instant.parse("2026-12-20T11:00:00Z").toEpochMilli(), items[0].updatedAt)
        assertFalse(items[1].dateKnown)
    }

    @Test
    fun storeKeepsTheBestRankDropsStaleFeedsAndClearsOnNoSignal() {
        val dir = java.nio.file.Files.createTempDirectory("destacados").toFile()
        try {
            val file = File(dir, "destacados.txt")
            val store = FeedProminenceStore(file)
            store.record("elmundo", listOf("a", "b"), now = now)
            store.record("bbc", listOf("b"), now = now)
            store.record("viejo", listOf("c"), now = now - FeedProminenceStore.MAX_AGE_MS - 1)
            assertEquals(mapOf("a" to 0, "b" to 0), FeedProminenceStore(file).ranks(now))
            store.record("elmundo", emptyList(), now = now)
            assertEquals(mapOf("b" to 0), store.ranks(now))
        } finally {
            dir.deleteRecursively()
        }
    }

    // --- En la Portada ---

    private fun article(id: String, feedId: String, title: String, hoursAgo: Long, extraMinutes: Long = 0) = ArticleEntity(
        id = id, feedId = feedId, title = title, contentMarkdown = title,
        url = "https://example.com/$id", publishedAt = now - hoursAgo * hour - extraMinutes * 60_000L
    )

    private val portada = listOf(
        "Récord de exportaciones agrícolas en Andalucía",
        "Nuevo telescopio detecta planeta helado lejano",
        "Liga europea de baloncesto cambia calendario",
        "Bolsa asiática cierra con fuertes pérdidas",
        "Festival de cine premia documental chileno",
        "Vacuna experimental contra malaria supera ensayo",
        "Incendio forestal obliga evacuar aldeas gallegas",
        "Parlamento noruego aprueba presupuesto energético"
    ).mapIndexed { i, title -> article("o$i", "feed-$i", title, hoursAgo = 2L * i) }

    /** Entre la 7.ª (hace 12 h) y la 8.ª (hace 14 h): sin señal se queda fuera de las 7. */
    private val featured = article("top", "elmundo", "Dimite la ministra de Hacienda tras la auditoría", hoursAgo = 12, extraMinutes = 30)

    @Test
    fun withoutSignalPortadaIsUnchanged() {
        val articles = portada + featured
        val clusters = VisualStoryClusterer.cluster(articles)
        val before = BriefingStoryBuilder.build(articles, clusters)
        val after = BriefingStoryBuilder.build(articles, clusters, prominenceRanks = emptyMap())
        assertEquals(before, after)
        assertFalse(after.any { it.lead.id == "top" })
    }

    @Test
    fun whatAnOutletPutsFirstMovesUpModerately() {
        val articles = portada + featured
        val clusters = VisualStoryClusterer.cluster(articles)
        val stories = BriefingStoryBuilder.build(articles, clusters, prominenceRanks = mapOf("top" to 0))
        val story = stories.first { it.lead.id == "top" }
        assertEquals(mapOf("top" to 0), story.prominentRanks)
        // Una hora de empujón: pasa a la de hace 12 h, no a las más nuevas.
        assertEquals(DailyBriefingSelector.MAX_BRIEFING_ITEMS - 1, stories.indexOf(story))
    }

    @Test
    fun prominenceDoesNotBeatAMuchNewerStory() {
        val old = article("viejo", "elmundo", "Dimite la ministra de Hacienda tras la auditoría", hoursAgo = 30)
        val articles = portada + old
        val stories = BriefingStoryBuilder.build(articles, VisualStoryClusterer.cluster(articles), prominenceRanks = mapOf("viejo" to 0))
        assertFalse(stories.any { it.lead.id == "viejo" })
    }

    @Test
    fun diversityStaysOneStoryPerOutletFirst() {
        // Todas las de un mismo medio arriba: la primera pasada sigue tomando una por medio.
        val many = (0 until 6).map { article("m$it", "elmundo", listOf(
            "Sube el precio de la luz en enero", "Huelga de médicos en Madrid", "Nevadas cortan carreteras en León",
            "El Supremo anula una sentencia", "Cierra una fábrica de coches en Vigo", "Récord de turistas en Canarias"
        )[it], hoursAgo = 0) }
        val articles = portada + many
        val ranks = many.mapIndexed { i, a -> a.id to i }.toMap()
        val stories = BriefingStoryBuilder.build(articles, VisualStoryClusterer.cluster(articles), prominenceRanks = ranks)
        assertEquals(1, stories.count { it.lead.feedId == "elmundo" })
    }
}
