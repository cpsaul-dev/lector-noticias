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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
import dev.cpsaul.noticias.ui.components.BRAND_TILE_TAG
import dev.cpsaul.noticias.ui.components.HEADER_DATE_TAG
import dev.cpsaul.noticias.ui.components.HEADER_PROFILE_TAG
import dev.cpsaul.noticias.ui.components.HeaderIconAction
import dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout
import dev.cpsaul.noticias.ui.components.MainHeader
import dev.cpsaul.noticias.ui.components.SYNC_WAVE_MIN_WIDTH
import dev.cpsaul.noticias.ui.components.SYNC_WAVE_TAG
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
import org.robolectric.annotation.GraphicsMode

/** 2.6.0: el progreso es un muelle que sale del nombre, apoyado en su base; al cargar, nada cambia de sitio. */
@RunWith(AndroidJUnit4::class)
class SyncWaveRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val appName: String get() = RobolectricDb.context().getString(R.string.app_name)

    private var syncing by mutableStateOf(false)

    private fun boundsOfText(text: String): Rect =
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun boundsOfTag(tag: String): Rect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** La onda no para de moverse: el reloj se avanza a mano para que la pantalla llegue al reposo. */
    private fun changeSyncing(value: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            syncing = value
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(if (value) 500 else 1_500)
    }

    private fun baselineOfText(text: String): Float {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return boundsOfText(text).top + results.single().firstBaseline
    }

    private fun checkWave(others: () -> List<Rect>) {
        compose.onAllNodesWithTag(SYNC_WAVE_TAG, useUnmergedTree = true).assertCountEquals(0)
        val before = others()
        changeSyncing(true)
        val name = boundsOfText(appName)
        val wave = boundsOfTag(SYNC_WAVE_TAG)
        val gap = with(compose.density) { 4.dp.toPx() }
        assertTrue("El muelle sale pegado al nombre: ${wave.left - name.right}", wave.left - name.right in 0f..gap)
        assertEquals("Se apoya en la base del nombre", baselineOfText(appName), wave.bottom, 1f)
        assertEquals("Al cargar no se mueve nada", before, others())
        changeSyncing(false)
        compose.onAllNodesWithTag(SYNC_WAVE_TAG, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("Al acabar tampoco", before, others())
    }

    @Test
    fun phoneHeaderShowsTheWaveBesideTheName() {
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
        checkWave { listOf(boundsOfText(appName), boundsOfTag(HEADER_DATE_TAG), boundsOfTag(HEADER_PROFILE_TAG)) }
    }

    @Test
    fun theWaveGrowsWithTheFeedsThatFinishAndFadesAtTheEnd() {
        var progress by mutableStateOf(0f)
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = appName,
                    onProfileClick = {},
                    applyStatusBarsPadding = false,
                    showBrand = true,
                    isSyncing = syncing,
                    syncProgress = { progress }
                )
            }
        }
        fun length(): Float = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo].current
        changeSyncing(true)
        val start = length()
        assertTrue("Al empezar ya se ve un trozo: $start", start > 0.05f)
        compose.runOnUiThread {
            progress = 0.5f
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("Crece al terminar fuentes", length() > start + 0.2f)
        compose.runOnUiThread {
            syncing = false
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(520)
        assertEquals("Al acabar llega al final", 0.93f, length(), 0.02f)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithTag(SYNC_WAVE_TAG, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun aLongerNameIsNotCutOnANarrowPhone() {
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = "D'Voile",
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
        compose.onNodeWithText("D'Voile", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertFalse("El nombre no se corta", results.single().isLineEllipsized(0))
        val wave = boundsOfTag(SYNC_WAVE_TAG)
        assertTrue("El muelle tiene sitio", wave.width >= with(compose.density) { SYNC_WAVE_MIN_WIDTH.toPx() })
        val listen = compose.onNodeWithContentDescription("Escuchar").fetchSemanticsNode().boundsInRoot
        assertTrue("Y no toca los iconos", wave.right <= listen.left)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theIconStandsForTheFirstLetterAndShrinksWithTheName() {
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = appName,
                    onProfileClick = {},
                    applyStatusBarsPadding = false,
                    showBrand = true,
                    leadingActions = { HeaderIconAction(Icons.Outlined.Headphones, contentDescription = "Escuchar", onClick = {}) },
                    actions = { HeaderIconAction(Icons.Outlined.Search, contentDescription = "Buscar", onClick = {}) }
                )
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(appName, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertFalse("El nombre no se corta", layout.isLineEllipsized(0))
        val fontSize = with(compose.density) { layout.layoutInput.style.fontSize.toPx() }
        val tile = boundsOfTag(BRAND_TILE_TAG)
        assertEquals("El icono mide lo que la letra", fontSize * 22 / 28, tile.height, 2f)
        assertEquals("Empieza donde el nombre", boundsOfText(appName).left, tile.left, 1f)
        assertEquals("Se apoya en la base", baselineOfText(appName), tile.bottom, fontSize / 28 + 2f)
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
        checkWave { listOf(boundsOfText("Portada"), boundsOfText("Aprender"), boundsOfTag(HEADER_PROFILE_TAG)) }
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
