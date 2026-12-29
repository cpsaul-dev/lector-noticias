package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.ui.components.NewsList
import dev.cpsaul.noticias.ui.components.edgeAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cómo entran las noticias nuevas en una lista ya abierta (2.5.3). */
@RunWith(AndroidJUnit4::class)
class NewsListArrivalRobolectricTest {
    @get:Rule
    val compose = createComposeRule()

    private var news by mutableStateOf((0 until 40).map { "n$it" })

    private fun show(columns: Int) = compose.setContent {
        // Como en la app: la lista recibe las noticias ya leídas del estado.
        val shown = news
        NewsList(contentPadding = PaddingValues(), columns = columns, order = shown) {
            news(shown, key = { it }) { Text(it, Modifier.height(80.dp)) }
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top.value

    @Test
    fun onThePhoneNewsPushTheRestDownWithoutAJump() {
        show(columns = 1)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { news = listOf("nueva") + news }
        val path = List(60) {
            compose.mainClock.advanceTimeByFrame()
            top("n0")
        }
        assertTrue("Sin saltos: $path", path.zipWithNext().all { (a, b) -> b - a < 25f })
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("Las nuevas, a la vista", 0f, top("nueva"), 0.5f)
        assertEquals(80f, path.last(), 0.5f)
    }

    @Test
    fun onTheTabletNewsShowAtTheTop() {
        show(columns = 3)
        compose.waitForIdle()
        news = listOf("nueva") + news
        compose.waitForIdle()
        assertEquals(0f, top("nueva"), 0.5f)
        assertEquals(0f, top("n1"), 0.5f)
        assertEquals("Pasa a la fila siguiente", 80f, top("n2"), 0.5f)
    }

    @Test
    fun onThePhoneThePlaceIsKeptFurtherDown() = keepsThePlace(columns = 1)

    @Test
    fun onTheTabletThePlaceIsKeptFurtherDown() = keepsThePlace(columns = 3)

    private fun keepsThePlace(columns: Int) {
        show(columns)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
        compose.waitForIdle()
        val before = top("n12")
        news = List(6) { "nueva$it" } + news
        compose.waitForIdle()
        assertTrue(compose.onNodeWithText("n12").isDisplayed())
        assertEquals(before, top("n12"), 0.5f)
    }

    @Test
    fun aTabWordIsNeverCut() {
        assertEquals("Entera y con aire", 1f, edgeAlpha(left = 20f, right = 300f, fade = 14f))
        assertEquals("Tocando el borde", 0f, edgeAlpha(left = 0f, right = 300f, fade = 14f))
        assertEquals("Cortada", 0f, edgeAlpha(left = 300f, right = -8f, fade = 14f))
    }
}
