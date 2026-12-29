package dev.cpsaul.noticias.ui.viewmodel

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncListHoldTest {
    private val hold = SyncListHold(maxHoldMs = 8_000)

    private fun article(id: String, isRead: Boolean = false) = ArticleEntity(
        id = id, feedId = "f", title = id, url = "https://e.at/$id", contentMarkdown = "", publishedAt = 0, isRead = isRead
    )

    private val old = listOf(article("a"), article("b"))

    @Test
    fun newArticlesEnterTogetherWhenTheSyncEnds() {
        hold.pick(old, syncing = false, now = 0)
        val first = hold.pick(listOf(article("c")) + old, syncing = true, now = 100)
        assertSame("Sin rehacer la Portada", old, first.articles)
        assertTrue(first.isHeld)
        val all = listOf(article("d"), article("c")) + old
        assertSame(old, hold.pick(all, syncing = true, now = 600).articles)
        val end = hold.pick(all, syncing = false, now = 900)
        assertSame(all, end.articles)
        assertFalse(end.isHeld)
    }

    @Test
    fun readingAndDeletingShowAtOnceDuringTheSync() {
        hold.pick(old, syncing = false, now = 0)
        val shown = hold.pick(listOf(article("c"), article("a", isRead = true)), syncing = true, now = 100).articles
        assertEquals(listOf(article("a", isRead = true)), shown)
    }

    @Test
    fun theFirstLoadDoesNotWait() {
        hold.pick(emptyList(), syncing = true, now = 0)
        assertEquals(old, hold.pick(old, syncing = true, now = 100).articles)
    }

    @Test
    fun aLongSyncShowsWhatItHasEveryFewSeconds() {
        hold.pick(old, syncing = false, now = 0)
        hold.pick(old, syncing = true, now = 1_000)
        val more = listOf(article("c")) + old
        assertSame(old, hold.pick(more, syncing = true, now = 8_900).articles)
        assertSame(more, hold.pick(more, syncing = true, now = 9_000).articles)
        val evenMore = listOf(article("d")) + more
        assertSame(more, hold.pick(evenMore, syncing = true, now = 9_500).articles)
    }
}
