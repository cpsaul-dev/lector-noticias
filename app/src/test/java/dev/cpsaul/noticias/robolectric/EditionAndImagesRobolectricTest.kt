package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.components.DecodedImageCache
import dev.cpsaul.noticias.ui.screens.BriefingScreen
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun decodedThumbnailIsReusedFromMemory() {
        val key = DecodedImageCache.key("/data/thumbs/a.jpg", 384)
        assertNull(DecodedImageCache.get(key))
        val bitmap = ImageBitmap(8, 8)
        DecodedImageCache.put(key, bitmap)
        assertSame(bitmap, DecodedImageCache.get(key))
        assertNull(DecodedImageCache.get(DecodedImageCache.key("/data/thumbs/a.jpg", 1080)))
    }
}
