package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.ui.components.PAGER_TOUCH_SLOP_FACTOR
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Artículos (Saúl, 1.12): un scroll vertical algo torcido no debe deslizar la pantalla de lado
 * (cambiar de categoría o de pestaña), y al volver de un artículo la lista debe seguir donde estaba,
 * con la misma categoría.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ArticlesScrollRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val longCategory = "Austria"
    private val otherCategory = "Ciencia"
    private val articleCount = 30

    private fun title(category: String, i: Int) = "Noticia de $category número ${i.toString().padStart(2, '0')}"

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            resetSingleton(NewsDatabase::class.java)
            resetSingleton(dev.cpsaul.noticias.learning.data.LearningDatabase::class.java)
            val config = Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                val now = System.currentTimeMillis()
                listOf(longCategory, otherCategory).forEachIndexed { f, cat ->
                    val feedId = "feed-$f"
                    dao.upsertFeed(
                        RobolectricDb.feed(id = feedId, title = "Fuente $cat").copy(category = cat, lastSyncedAt = now)
                    )
                    val count = if (cat == longCategory) articleCount else 3
                    dao.upsertArticles(
                        (0 until count).map { i ->
                            RobolectricDb.article(
                                id = "art-$f-$i",
                                title = title(cat, i),
                                body = "Cuerpo de prueba.",
                                feedId = feedId,
                                // La más nueva arriba: la 00 es la primera de la lista.
                                publishedAt = now - (f * 100 + i) * 60_000L
                            )
                        }
                    )
                }
            }
        }
    }

    private fun resetSingleton(type: Class<*>) {
        runCatching {
            type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = context.getString(id)

    private fun pill(id: Int) = compose.onAllNodesWithContentDescription(text(id)).onFirst()

    /**
     * Las pestañas de categoría salen cuando Room entrega las fuentes, en otro hilo: `waitForIdle` no
     * lo espera y a veces «Todas» aún no existía (test inestable desde la 1.13.4). Se espera a que esté.
     */
    private fun tab(label: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        return compose.onAllNodesWithText(label).onFirst()
    }

    /**
     * Si el texto se ve en pantalla. No basta con que exista: el pager guarda compuesta la página
     * de «Todas» (que también trae las de Austria) aunque no se vea.
     */
    private fun exists(text: String): Boolean {
        val nodes = compose.onAllNodesWithText(text)
        return nodes.fetchSemanticsNodes().indices.any { nodes[it].isDisplayed() }
    }

    private fun openArticles() {
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription(text(R.string.nav_feed)).fetchSemanticsNodes().isNotEmpty()
        }
        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        pill(R.string.nav_feed).assertIsSelected()
    }

    @Test
    fun pagerNeedsAClearlyHorizontalGesture() {
        assertEquals(3f, PAGER_TOUCH_SLOP_FACTOR)
    }

    @Test
    fun aSlightlyDiagonalScrollDoesNotChangeCategoryOrTab() {
        openArticles()
        tab(text(R.string.feed_all_categories)).assertIsSelected()
        // Scroll hacia arriba torcido unos 35° hacia la izquierda: antes el pager de categorías
        // ganaba el gesto (pasaba antes su umbral horizontal) y la pantalla se deslizaba de lado.
        compose.onRoot().performTouchInput {
            val start = Offset(centerX + 150f, centerY + 200f)
            swipe(start = start, end = Offset(start.x - 300f, start.y - 210f), durationMillis = 200)
        }
        compose.waitForIdle()
        pill(R.string.nav_feed).assertIsSelected()
        tab(text(R.string.feed_all_categories)).assertIsSelected()
    }

    @Test
    fun comingBackFromAnArticleKeepsTheListPositionAndCategory() {
        openArticles()
        tab(longCategory).performClick()
        compose.waitForIdle()
        tab(longCategory).assertIsSelected()
        assertTrue(exists(title(longCategory, 0)))

        val target = title(longCategory, 20)
        var tries = 0
        while (!exists(target) && tries < 20) {
            compose.onRoot().performTouchInput {
                swipeUp(startY = bottom - 400f, endY = top + 700f, durationMillis = 800)
            }
            compose.waitForIdle()
            tries++
        }
        assertTrue("No se llegó a «$target» bajando la lista", exists(target))
        // La primera ya no está a la vista: se ha bajado de verdad.
        assertTrue(!exists(title(longCategory, 0)))

        val targets = compose.onAllNodesWithText(target)
        targets[targets.fetchSemanticsNodes().indices.first { targets[it].isDisplayed() }].performClick()
        compose.waitForIdle()
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()

        pill(R.string.nav_feed).assertIsSelected()
        tab(longCategory).assertIsSelected()
        assertTrue("«$target» no se ve al volver", exists(target))
        assertTrue(
            "La lista volvió arriba al salir del artículo",
            !exists(title(longCategory, 0))
        )
    }
}
