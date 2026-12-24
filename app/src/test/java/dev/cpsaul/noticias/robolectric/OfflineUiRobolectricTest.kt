package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.components.PullToSync
import dev.cpsaul.noticias.ui.screens.FeedScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 1.34.0: actualizar no tapa las noticias y sin red se avisa en una línea. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
class OfflineUiRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int): String = RobolectricDb.context().getString(id)

    @Test
    fun pullIndicatorGoesAwayByItself() {
        var syncs = 0
        lateinit var state: PullToRefreshState
        compose.setContent {
            MaterialTheme {
                state = rememberPullToRefreshState()
                PullToSync(onSync = { syncs++ }, state = state) {
                    LazyColumn(Modifier.fillMaxSize().testTag("lista")) {
                        items(40) { Text("Noticia $it") }
                    }
                }
            }
        }
        compose.onNodeWithTag("lista").performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        assertEquals(1, syncs)
        assertEquals(0f, state.distanceFraction, 0.001f)
    }

    private fun showArticles(isSyncing: Boolean, isOffline: Boolean) = compose.setContent {
        MaterialTheme {
            FeedScreen(
                articles = listOf(RobolectricDb.article(id = "a", title = "Noticia guardada", body = "Texto.")),
                feedTitlesById = mapOf("feed-1" to "Der Standard"),
                existingFeedUrls = emptySet(),
                categories = emptyList(),
                selectedCategory = null,
                searchQuery = "",
                isSyncing = isSyncing,
                isAddingFeed = false,
                onSearchChange = {},
                onSelectCategory = {},
                onSelectArticle = {},
                onToggleBookmark = {},
                onToggleRead = {},
                onShareArticle = {},
                onOpenUrl = {},
                onSyncNow = {},
                onAddFeed = { _, _, _, _ -> },
                bottomPadding = PaddingValues(),
                isOffline = isOffline
            )
        }
    }

    @Test
    fun offlineShowsTheNoticeAndTheSavedNews() {
        showArticles(isSyncing = false, isOffline = true)
        compose.onNodeWithText(text(R.string.offline_notice)).assertIsDisplayed()
        compose.onAllNodesWithText("Noticia guardada").onFirst().assertIsDisplayed()
        compose.onAllNodesWithTag("sync_line").assertCountEquals(0)
    }

    @Test
    fun syncingShowsOnlyAThinLine() {
        showArticles(isSyncing = true, isOffline = false)
        compose.onNodeWithTag("sync_line").assertExists()
        compose.onAllNodesWithText(text(R.string.offline_notice)).assertCountEquals(0)
        compose.onAllNodesWithText("Noticia guardada").onFirst().assertIsDisplayed()
    }
}
