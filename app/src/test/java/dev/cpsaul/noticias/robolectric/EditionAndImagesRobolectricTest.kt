package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.components.DecodedImageCache
import dev.cpsaul.noticias.ui.components.SizedLruCache
import dev.cpsaul.noticias.ui.screens.BriefingScreen
import dev.cpsaul.noticias.ui.screens.ReaderPositions
import dev.cpsaul.noticias.ui.screens.estimateReadingMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cierre de la edición diaria y caché de miniaturas. */
@RunWith(AndroidJUnit4::class)
class EditionAndImagesRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int): String = RobolectricDb.context().getString(id)

    private fun edition(allRead: Boolean) = listOf(
        RobolectricDb.article(id = "a", title = "Primera noticia", body = "Texto uno.").copy(isRead = allRead),
        RobolectricDb.article(id = "b", title = "Segunda noticia", body = "Texto dos.").copy(isRead = allRead)
    )

    private fun show(allRead: Boolean) {
        compose.setContent {
            MaterialTheme {
                BriefingScreen(
                    articles = edition(allRead),
                    feedTitlesById = mapOf("feed-1" to "Der Standard"),
                    existingFeedUrls = emptySet(),
                    isSyncing = false,
                    isAddingFeed = false,
                    onSelectArticle = {},
                    onToggleBookmark = {},
                    onToggleRead = {},
                    onShareArticle = {},
                    onOpenUrl = {},
                    onSyncNow = {},
                    onAddFeed = { _, _, _, _ -> },
                    bottomPadding = PaddingValues()
                )
            }
        }
    }

    @Test
    fun editionEndsWithAClose() {
        show(allRead = false)
        val close = text(R.string.briefing_end)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(close))
        compose.onNodeWithText(close).assertExists()
    }

    @Test
    fun readEditionSaysYouAreUpToDate() {
        show(allRead = true)
        val done = text(R.string.briefing_end_done)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(done))
        compose.onNodeWithText(done).assertExists()
    }

    @Test
    fun cacheKeyDependsOnPathAndSize() {
        val small = DecodedImageCache.key("/data/thumbs/a.jpg", 384)
        assertNotEquals(small, DecodedImageCache.key("/data/thumbs/a.jpg", 1080))
        assertNull(DecodedImageCache.get(DecodedImageCache.key("/data/thumbs/nunca.jpg", 384)))
    }

    @Test
    fun lruDropsTheOldestWhenFull() {
        val cache = SizedLruCache<String>(maxBytes = 10) { it.length.toLong() }
        cache.put("a", "12345")
        cache.put("b", "12345")
        assertEquals("12345", cache.get("a")) // «a» pasa a ser la más reciente
        cache.put("c", "123")
        assertNull(cache.get("b"))
        assertEquals("12345", cache.get("a"))
        assertEquals("123", cache.get("c"))
        assertEquals(2, cache.size())
    }

    @Test
    fun readingTimeCountsWordsInOnePass() {
        assertEquals(1, estimateReadingMinutes(""))
        assertEquals(1, estimateReadingMinutes("una dos tres"))
        val long = List(570) { "palabra" }.joinToString(" \n\t ")
        assertEquals(3, estimateReadingMinutes("  $long  "))
    }

    @Test
    fun readerRemembersWhereYouStoppedUntilYouFinish() {
        ReaderPositions.save("medio", index = 7, offset = 120, finished = false)
        assertEquals(7 to 120, ReaderPositions.get("medio"))
        ReaderPositions.save("medio", index = 12, offset = 0, finished = true)
        assertNull(ReaderPositions.get("medio"))
    }
}
