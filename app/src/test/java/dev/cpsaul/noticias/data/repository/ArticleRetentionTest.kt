package dev.cpsaul.noticias.data.repository

import dev.cpsaul.noticias.data.local.RetentionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleRetentionTest {

    private fun rows(feed: String, count: Int, from: Long) =
        (0 until count).map { RetentionRow(id = "$feed-$it", feedId = feed, publishedAt = from + it) }

    @Test
    fun eachFeedKeepsItsNewestUpToTheCap() {
        val drop = ArticleRetention.idsToDrop(rows("orf", 150, 1_000) + rows("cocina", 20, 0), perFeed = 100, total = 10_000)
        assertEquals(50, drop.size)
        // Se van las más antiguas de ORF; las recetas, aunque más viejas, se quedan todas.
        assertTrue(drop.all { it.startsWith("orf-") && it.substringAfter('-').toInt() < 50 })
    }

    @Test
    fun theTotalCapIsSharedByTurnsSoNoFeedIsEmptied() {
        val all = rows("a", 100, 10_000) + rows("b", 100, 5_000) + rows("recetas", 10, 0)
        val drop = ArticleRetention.idsToDrop(all, perFeed = 100, total = 60).toSet()
        val kept = all.map { it.id }.filterNot { it in drop }
        assertEquals(60, kept.size)
        assertEquals(10, kept.count { it.startsWith("recetas") })
        assertEquals(25, kept.count { it.startsWith("a-") })
        assertEquals(25, kept.count { it.startsWith("b-") })
    }

    @Test
    fun nothingIsDroppedBelowTheCaps() {
        assertTrue(ArticleRetention.idsToDrop(rows("a", 10, 0)).isEmpty())
    }
}
