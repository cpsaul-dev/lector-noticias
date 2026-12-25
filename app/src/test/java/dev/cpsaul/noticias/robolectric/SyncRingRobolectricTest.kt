package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.components.HEADER_DATE_TAG
import dev.cpsaul.noticias.ui.components.HEADER_PROFILE_TAG
import dev.cpsaul.noticias.ui.components.HeaderIconAction
import dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout
import dev.cpsaul.noticias.ui.components.MainHeader
import dev.cpsaul.noticias.ui.components.SYNC_RING_TAG
import dev.cpsaul.noticias.ui.components.TopTabsBar
import dev.cpsaul.noticias.ui.components.adaptiveLayoutFor
import dev.cpsaul.noticias.ui.screens.BriefingScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 1.42.1: el progreso es un círculo a la derecha del nombre y, al cargar, nada cambia de sitio. */
@RunWith(AndroidJUnit4::class)
class SyncRingRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val appName: String get() = RobolectricDb.context().getString(R.string.app_name)

    private var syncing by mutableStateOf(false)

    private fun boundsOfText(text: String): Rect =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun boundsOfTag(tag: String): Rect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** El círculo no para de girar: el reloj se avanza a mano para que la pantalla llegue al reposo. */
    private fun changeSyncing(value: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            syncing = value
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private fun checkRing(others: () -> List<Rect>) {
        compose.onAllNodesWithTag(SYNC_RING_TAG, useUnmergedTree = true).assertCountEquals(0)
        val before = others()
        changeSyncing(true)
        val name = boundsOfText(appName)
        val ring = boundsOfTag(SYNC_RING_TAG)
        assertTrue("El círculo va a la derecha del nombre", ring.left >= name.right)
        assertTrue("El círculo va centrado con el nombre", kotlin.math.abs(ring.center.y - name.center.y) <= 2f)
        assertEquals("Al cargar no se mueve nada", before, others())
        changeSyncing(false)
        compose.onAllNodesWithTag(SYNC_RING_TAG, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("Al acabar tampoco", before, others())
    }

    @Test
    fun phoneHeaderShowsTheRingBesideTheName() {
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = appName,
                    onProfileClick = {},
                    applyStatusBarsPadding = false,
                    showBrand = true,
                    isSyncing = syncing
                )
            }
        }
        checkRing { listOf(boundsOfText(appName), boundsOfTag(HEADER_DATE_TAG), boundsOfTag(HEADER_PROFILE_TAG)) }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun aLongerNameIsNotCutOnANarrowPhone() {
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = "The Voile",
                    onProfileClick = {},
                    applyStatusBarsPadding = false,
                    showBrand = true,
                    isSyncing = true,
                    leadingActions = { HeaderIconAction(Icons.Outlined.Headphones, contentDescription = "Escuchar", onClick = {}) },
                    actions = { HeaderIconAction(Icons.Outlined.Search, contentDescription = "Buscar", onClick = {}) }
                )
            }
        }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(500)
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("The Voile", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertFalse("El nombre no se corta", results.single().isLineEllipsized(0))
        val ring = boundsOfTag(SYNC_RING_TAG)
        assertEquals("El círculo sale entero", with(compose.density) { 18.dp.toPx() }, ring.width, 1f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun tabletBarKeepsItsTabsInPlace() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalAdaptiveLayout provides adaptiveLayoutFor(1280, 800)) {
                    TopTabsBar(
                        title = appName,
                        tabs = listOf("Portada", "Todas", "Aprender"),
                        selectedIndex = 0,
                        onSelect = {},
                        onProfileClick = {},
                        profilePhoto = null,
                        profileName = "",
                        isSyncing = syncing
                    )
                }
            }
        }
        checkRing { listOf(boundsOfText("Portada"), boundsOfText("Aprender"), boundsOfTag(HEADER_PROFILE_TAG)) }
    }

    @Test
    fun frontPageNewsDoNotJumpWhileSyncing() {
        compose.setContent {
            MaterialTheme {
                BriefingScreen(
                    articles = listOf(RobolectricDb.article(id = "a", title = "Primera noticia", body = "Texto uno.")),
                    feedTitlesById = mapOf("feed-1" to "Der Standard"),
                    existingFeedUrls = emptySet(),
                    isSyncing = syncing,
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
        val before = boundsOfText("Primera noticia")
        val syncNow = RobolectricDb.context().getString(R.string.action_sync_now)
        compose.onNodeWithContentDescription(syncNow).assertIsEnabled()
        changeSyncing(true)
        compose.onNodeWithContentDescription(syncNow).assertIsNotEnabled()
        assertEquals("La noticia no sube al empezar a cargar", before, boundsOfText("Primera noticia"))
        changeSyncing(false)
        assertEquals("Ni baja al acabar", before, boundsOfText("Primera noticia"))
    }
}
