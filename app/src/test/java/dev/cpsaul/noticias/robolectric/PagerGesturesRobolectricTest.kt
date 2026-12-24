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
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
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
        PagerGestureSlop(tabs) { tabsEnabled ->
            HorizontalPager(tabs, Modifier.fillMaxSize(), userScrollEnabled = tabsEnabled, flingBehavior = quickPagerFling(tabs)) { tab ->
                PageContentSlop {
                    if (tab == 1) {
                        Column(Modifier.fillMaxSize()) {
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

    @Test
    fun aHorizontalSwipeStillChangesCategoryAndTab() {
        drag(300f, 700f, swipeLine(20.0))
        assertEquals(2, sections.currentPage)
        drag(100f, 700f, swipeLine(5.0, toX = 1))
        assertEquals(1, sections.currentPage)
        assertEquals(1, tabs.currentPage)
        // Desde la cabecera se cambia de pestaña, y desde la primera categoría también.
        drag(300f, 60f, swipeLine(10.0))
        assertEquals(2, tabs.currentPage)
        compose.runOnIdle { scope.launch { tabs.scrollToPage(1); sections.scrollToPage(0) } }
        compose.waitForIdle()
        // Aquí el pager de categorías le pasa el gesto al de pestañas, que cambia al pasar de la mitad.
        drag(80f, 700f, (1..20).map { Offset(it * 14f, 0f) })
        assertEquals(0, tabs.currentPage)
    }

    private companion object {
        const val HEADER_DP = 100
        const val ROW_DP = 48
    }
}
