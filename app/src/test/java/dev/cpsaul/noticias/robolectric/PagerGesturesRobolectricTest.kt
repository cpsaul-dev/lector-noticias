package dev.cpsaul.noticias.robolectric

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.ui.components.NestedPagerGate
import dev.cpsaul.noticias.ui.components.PageContentSlop
import dev.cpsaul.noticias.ui.components.PagerGestureSlop
import dev.cpsaul.noticias.ui.components.RowGestureLock
import dev.cpsaul.noticias.ui.components.quickPagerFling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bajar con el dedo no debe mover la pantalla de lado (Saúl, 1.37.1). Misma estructura que Artículos:
 * pestañas > cabecera, fila de categorías y categorías > lista. El umbral es el de un móvil (8 dp):
 * Robolectric trae 16 dp y con él no se veía el fallo del pulgar en arco.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PagerGesturesRobolectricTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val density = 3f
    private lateinit var tabs: PagerState
    private lateinit var sections: PagerState
    private lateinit var row: LazyListState
    private lateinit var lists: List<LazyListState>
    private lateinit var scope: CoroutineScope

    /** Lo más lejos (en páginas) que se ha visto cualquiera de los dos pagers de donde estaba. */
    private var maxSideways = 0f

    @Before
    fun setUp() {
        compose.setContent {
            val base = LocalViewConfiguration.current
            val phone = remember(base) {
                object : ViewConfiguration by base {
                    override val touchSlop: Float = 8f * density
                }
            }
            CompositionLocalProvider(LocalViewConfiguration provides phone) { ArticlesLikeScreen() }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun ArticlesLikeScreen() {
        tabs = rememberPagerState(1) { 3 }
        sections = rememberPagerState(1) { 5 }
        row = rememberLazyListState()
        lists = List(5) { rememberLazyListState() }
        scope = rememberCoroutineScope()
        val gate = remember(tabs, sections) { NestedPagerGate(tabs, 1, sections) }
        PagerGestureSlop(tabs, gate) { tabsEnabled ->
            HorizontalPager(tabs, Modifier.fillMaxSize(), userScrollEnabled = tabsEnabled, flingBehavior = quickPagerFling(tabs)) { tab ->
                PageContentSlop {
                    if (tab == 1) {
                        Column(Modifier.fillMaxSize().nestedScroll(gate.connection)) {
                            Box(Modifier.fillMaxWidth().height(HEADER_DP.dp))
                            RowGestureLock { rowModifier ->
                                LazyRow(rowModifier.fillMaxWidth().height(ROW_DP.dp), row) {
                                    items(12) { Box(Modifier.size(90.dp, ROW_DP.dp)) }
                                }
                            }
                            PagerGestureSlop(sections) { sectionsEnabled ->
                                HorizontalPager(
                                    sections,
                                    Modifier.fillMaxSize(),
                                    userScrollEnabled = sectionsEnabled,
                                    flingBehavior = quickPagerFling(sections)
                                ) { page ->
                                    PageContentSlop {
                                        LazyColumn(Modifier.fillMaxSize(), lists[page]) {
                                            items(200) { Box(Modifier.fillMaxWidth().height(80.dp)) }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun position(state: PagerState) = state.currentPage + state.currentPageOffsetFraction

    /** Un dedo que recorre [path] (dp desde el punto de partida), un punto por fotograma, y se levanta. */
    private fun drag(x: Float, y: Float, path: List<Offset>) {
        val tabs0 = position(tabs)
        val sections0 = position(sections)
        val start = Offset(x, y) * density
        maxSideways = 0f
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { down(start) }
        path.forEach { point ->
            compose.onRoot().performTouchInput { moveTo(start + point * density) }
            compose.mainClock.advanceTimeByFrame()
            maxSideways = maxOf(maxSideways, abs(position(tabs) - tabs0), abs(position(sections) - sections0))
        }
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** Recta de 200 dp con [degrees] respecto a la horizontal; [toX] y [toY] dan el sentido. */
    private fun line(degrees: Double, toX: Int = -1, toY: Int = -1, points: Int = 25): List<Offset> {
        val radians = Math.toRadians(degrees)
        return (1..points).map {
            val length = 200f * it / points
            Offset(toX * length * cos(radians).toFloat(), toY * length * sin(radians).toFloat())
        }
    }

    /** La misma recta, a la velocidad de un deslizamiento normal para pasar de página. */
    private fun swipeLine(degrees: Double, toX: Int = -1) = line(degrees, toX = toX, points = 10)

    private fun assertNothingMovedSideways(what: String) {
        assertEquals("$what: la pantalla se movió de lado", 0f, maxSideways, 0.001f)
        assertEquals(1, tabs.currentPage)
    }

    private fun listMoved(page: Int) = lists[page].firstVisibleItemIndex > 0

    @Test
    fun aThumbArcScrollsTheList() {
        val arc = 20f
        val path = (1..8).map { Offset(-arc * it / 8, -arc * 0.3f * it / 8) } +
            (1..30).map { Offset(-arc - it * 0.5f, -arc * 0.3f - it * 7f) }
        drag(300f, 700f, path)
        assertNothingMovedSideways("Pulgar en arco")
        assertTrue("La lista no bajó", listMoved(1))
    }

    @Test
    fun touchingWhileThePageSettlesScrollsTheList() {
        for (millis in listOf(150L, 200L, 300L)) {
            compose.runOnIdle { scope.launch { sections.scrollToPage(1); lists[2].scrollToItem(0) } }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { scope.launch { sections.animateScrollToPage(2) } }
            compose.mainClock.advanceTimeBy(millis)
            assertTrue("A los $millis ms ya no se está colocando", sections.isScrollInProgress)
            drag(300f, 700f, line(75.0))
            assertTrue("A los $millis ms la página se fue de lado: $maxSideways", maxSideways < 0.15f)
            assertEquals(2f, position(sections), 0.001f)
            assertTrue("A los $millis ms la lista no bajó", listMoved(2))
        }
    }

    @Test
    fun aVerticalDragOnTheHeaderDoesNothingSideways() {
        for (degrees in listOf(80.0, 70.0, 60.0, 40.0)) {
            drag(300f, 60f, line(degrees, toY = 1))
            assertNothingMovedSideways("Cabecera a $degrees°")
        }
    }

    @Test
    fun aVerticalDragOnTheCategoryRowDoesNothingSideways() {
        for (degrees in listOf(80.0, 70.0, 60.0, 40.0)) {
            for (toX in listOf(-1, 1)) {
                drag(200f, HEADER_DP + 24f, line(degrees, toX = toX, toY = 1))
                assertNothingMovedSideways("Fila a $degrees°")
                assertEquals(0, row.firstVisibleItemIndex)
                assertEquals(0, row.firstVisibleItemScrollOffset)
            }
        }
    }

    @Test
    fun theCategoryRowScrollsButDoesNotDragTheTabAtItsEnd() {
        drag(100f, HEADER_DP + 24f, line(3.0, toX = 1))
        assertNothingMovedSideways("Fila en su tope")
        drag(300f, HEADER_DP + 24f, line(3.0))
        assertTrue("La fila ya no se desliza", row.firstVisibleItemIndex > 0)
    }

    private fun goTo(tab: Int, section: Int) {
        compose.runOnIdle { scope.launch { tabs.scrollToPage(tab); sections.scrollToPage(section) } }
        compose.waitForIdle()
    }

    /** Un dedo que cruza 280 dp de lado: [toX] = 1 hacia la página anterior, -1 hacia la siguiente. */
    private fun longSwipe(toX: Int, y: Float = 700f) =
        drag(if (toX > 0) 80f else 330f, y, (1..20).map { Offset(toX * it * 14f, 0f) })

    @Test
    fun aHorizontalSwipeStillChangesCategory() {
        drag(300f, 700f, swipeLine(20.0))
        assertEquals(2, sections.currentPage)
        drag(100f, 700f, swipeLine(5.0, toX = 1))
        assertEquals(1, sections.currentPage)
        assertEquals(1, tabs.currentPage)
    }

    @Test
    fun theTabChangesOnlyFromTheFirstOrLastCategory() {
        for (y in listOf(700f, 60f)) {
            goTo(1, 0)
            longSwipe(toX = 1, y = y)
            assertEquals("Desde la primera, a Portada (y=$y)", 0, tabs.currentPage)
            goTo(1, 4)
            longSwipe(toX = -1, y = y)
            assertEquals("Desde la última, a Aprender (y=$y)", 2, tabs.currentPage)
        }
    }

    @Test
    fun theHeaderDoesNotChangeTheTabFromOtherCategories() {
        // En la primera no se salta a Aprender, en la última no se salta a Portada, y en medio nada.
        for ((section, toX) in listOf(0 to -1, 4 to 1, 1 to 1, 1 to -1, 2 to 1, 2 to -1)) {
            goTo(1, section)
            longSwipe(toX, y = 60f)
            assertNothingMovedSideways("Cabecera en la categoría $section hacia $toX")
        }
    }

    @Test
    fun aSwipeWhileTheCategorySettlesDoesNotChangeTheTab() {
        var checked = 0
        for ((from, to) in listOf(1 to 2, 2 to 1, 3 to 4, 1 to 0)) {
            for (millis in listOf(50L, 100L, 150L, 200L, 300L)) {
                goTo(1, from)
                compose.mainClock.autoAdvance = false
                compose.runOnUiThread { scope.launch { sections.animateScrollToPage(to) } }
                compose.mainClock.advanceTimeBy(millis)
                val settling = sections.isScrollInProgress
                longSwipe(toX = if (to > from) -1 else 1)
                if (settling) checked++
                if (settling) assertEquals("De $from a $to a los $millis ms", 1f, position(tabs), 0.001f)
            }
        }
        assertTrue("Ningún toque cayó mientras se colocaba", checked > 0)
    }

    @Test
    fun aSecondSwipeWhileArrivingAtArticlesDoesNotSkipIt() {
        var checked = 0
        for (millis in (100L..500L step 25)) {
            goTo(0, 1)
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { scope.launch { tabs.animateScrollToPage(1) } }
            compose.mainClock.advanceTimeBy(millis)
            if (tabs.currentPage != 1 || !tabs.isScrollInProgress) continue
            checked++
            longSwipe(toX = -1)
            assertEquals("A los $millis ms", 1f, position(tabs), 0.001f)
        }
        assertTrue("Ningún toque cayó mientras se colocaba", checked > 0)
    }

    /** Ningún pager puede quedarse quieto entre dos páginas (captura de Saúl, 2.1.0: Artículos | Aprender). */
    private fun assertAtRest(what: String) {
        assertEquals("$what: las pestañas se quedaron a medias", 0f, tabs.currentPageOffsetFraction, 0.001f)
        assertEquals("$what: las categorías se quedaron a medias", 0f, sections.currentPageOffsetFraction, 0.001f)
    }

    /** Arrastra [dp] de lado en [points] fotogramas y, si [holdFrames] > 0, espera con el dedo quieto. */
    private fun sideways(dp: Float, points: Int, holdFrames: Int = 0) =
        (1..points).map { Offset(dp * it / points, 0f) } + List(holdFrames) { Offset(dp, 0f) }

    @Test
    fun aSwipeReleasedHalfwayNeverLeavesTheTabsBetweenTwoPages() {
        for ((section, toX) in listOf(4 to -1, 0 to 1)) {
            val x = if (toX > 0) 80f else 330f
            for (y in listOf(700f, 60f)) {
                for (dp in listOf(60f, 100f, 150f, 180f, 220f, 280f)) {
                    goTo(1, section)
                    drag(x, y, sideways(toX * dp, points = 20, holdFrames = 12))
                    assertAtRest("Soltar a $dp dp desde la categoría $section (y=$y)")
                }
            }
        }
    }

    @Test
    fun aShortFastSwipeAtTheEndChangesTheTab() {
        for ((section, toX, tab) in listOf(Triple(4, -1, 2), Triple(0, 1, 0))) {
            for (y in listOf(700f, 60f)) {
                goTo(1, section)
                drag(if (toX > 0) 80f else 330f, y, sideways(toX * 150f, points = 8))
                assertAtRest("Deslizar rápido desde la categoría $section (y=$y)")
                assertEquals("Deslizar rápido desde la categoría $section (y=$y)", tab, tabs.currentPage)
            }
        }
    }

    @Test
    fun goingBackBeforeReleasingReturnsToArticles() {
        for ((section, toX) in listOf(4 to -1, 0 to 1)) {
            for (y in listOf(700f, 60f)) {
                goTo(1, section)
                val out = sideways(toX * 170f, points = 12)
                val back = (1..4).map { Offset(toX * (170f - 15f * it), 0f) }
                drag(if (toX > 0) 80f else 330f, y, out + back)
                assertAtRest("Volver atrás desde la categoría $section (y=$y)")
                assertEquals("Volver atrás desde la categoría $section (y=$y)", 1, tabs.currentPage)
                assertEquals(section, sections.currentPage)
            }
        }
    }

    @Test
    fun aCancelledGestureNeverLeavesTheTabsBetweenTwoPages() {
        for (y in listOf(700f, 60f)) {
            goTo(1, 4)
            compose.mainClock.autoAdvance = false
            compose.onRoot().performTouchInput { down(Offset(330f, y) * density) }
            sideways(-150f, points = 12).forEach { point ->
                compose.onRoot().performTouchInput { moveTo((Offset(330f, y) + point) * density) }
                compose.mainClock.advanceTimeByFrame()
            }
            assertTrue("El gesto no movió la pestaña", tabs.currentPageOffsetFraction > 0.1f)
            compose.onRoot().performTouchInput { cancel() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertAtRest("Gesto cancelado (y=$y)")
        }
    }

    @Test
    fun aTouchWhileTheTabSettlesNeverLeavesItBetweenTwoPages() {
        for (y in listOf(700f, 60f)) {
            for (frames in 0..20 step 2) {
                goTo(1, 4)
                compose.mainClock.autoAdvance = false
                compose.onRoot().performTouchInput { down(Offset(330f, y) * density) }
                sideways(-150f, points = 10).forEach { point ->
                    compose.onRoot().performTouchInput { moveTo((Offset(330f, y) + point) * density) }
                    compose.mainClock.advanceTimeByFrame()
                }
                compose.onRoot().performTouchInput { up() }
                repeat(frames) { compose.mainClock.advanceTimeByFrame() }
                drag(200f, y, List(3) { Offset.Zero })
                assertAtRest("Tocar $frames fotogramas después (y=$y)")
            }
        }
    }

    @Test
    fun aPagerLeftStillBetweenTwoPagesSettlesByItself() {
        for (pager in listOf(tabs, sections)) {
            compose.runOnIdle { pager.dispatchRawDelta(150f * density) }
            // waitForIdle no espera a los delay(): hay que pasar la espera a mano.
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            assertAtRest("Pager parado a medias")
            assertEquals(1, pager.currentPage)
        }
    }

    private companion object {
        const val HEADER_DP = 100
        const val ROW_DP = 48
    }
}
