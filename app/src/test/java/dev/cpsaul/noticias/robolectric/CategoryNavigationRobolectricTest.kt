package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Navegación horizontal de Artículos (captura de Saúl, 1.1.0): la fila de categorías debe seguir
 * a la categoría elegida, deslizar debe cambiar de categoría, y desde la primera o la última
 * categoría el gesto debe seguir hacia Edición o Aprender.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class CategoryNavigationRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // Ordenadas como las ordena la app (alfabético). Bastantes para que no quepan en la fila.
    private val categories = listOf(
        "Actualidad", "Austria", "Ciencia", "Cultura", "Deportes", "Economía", "General", "Tecnología"
    )

    private fun articleTitle(category: String) = "Noticia de prueba sobre $category"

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
                categories.forEachIndexed { i, cat ->
                    val feedId = "feed-$i"
                    dao.upsertFeed(
                        RobolectricDb.feed(id = feedId, title = "Fuente $i").copy(category = cat, lastSyncedAt = now)
                    )
                    dao.upsertArticles(
                        listOf(
                            RobolectricDb.article(
                                id = "art-$i",
                                title = articleTitle(cat),
                                body = "Cuerpo de prueba.",
                                feedId = feedId,
                                publishedAt = now - i * 60_000L
                            )
                        )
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

    private fun tab(label: String) = compose.onAllNodesWithText(label).onFirst()

    private fun openArticles() {
        compose.waitForIdle()
        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        pill(R.string.nav_feed).assertIsSelected()
    }

    private fun swipePager(toLeft: Boolean) {
        // A media pantalla: sobre la lista, no sobre la fila de categorías.
        compose.onRoot().performTouchInput {
            if (toLeft) {
                swipeLeft(startX = right - 20f, endX = left + 20f, durationMillis = 200)
            } else {
                swipeRight(startX = left + 20f, endX = right - 20f, durationMillis = 200)
            }
        }
        compose.waitForIdle()
    }

    private fun assertTabFullyOnScreen(label: String) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = tab(label).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "«$label» se sale de la pantalla: $bounds en $root",
            bounds.left >= root.left && bounds.right <= root.right
        )
    }

    @Test
    fun tappingAFarCategoryScrollsTheRowSoItStaysVisible() {
        openArticles()
        // Se va tocando la siguiente categoría hasta la última: cada una debe quedar entera a la vista.
        categories.forEach { cat ->
            tab(cat).performClick()
            compose.waitForIdle()
            tab(cat).assertIsSelected()
            assertTabFullyOnScreen(cat)
            compose.onAllNodesWithText(articleTitle(cat)).onFirst().assertExists()
        }
    }

    @Test
    fun swipingChangesCategoryAndTheRowFollows() {
        openArticles()
        tab(text(R.string.feed_all_categories)).assertIsSelected()
        categories.forEach { cat ->
            swipePager(toLeft = true)
            pill(R.string.nav_feed).assertIsSelected()
            tab(cat).assertIsSelected()
            assertTabFullyOnScreen(cat)
        }
    }

    @Test
    fun swipingPastTheLastCategoryGoesToAprender() {
        openArticles()
        tab(categories.last()).performClick()
        compose.waitForIdle()
        tab(categories.last()).assertIsSelected()
        swipePager(toLeft = true)
        pill(R.string.nav_learn).assertIsSelected()
        pill(R.string.nav_feed).assertIsNotSelected()
    }

    @Test
    fun swipingBackFromTodasGoesToEdicion() {
        openArticles()
        tab(text(R.string.feed_all_categories)).assertIsSelected()
        swipePager(toLeft = false)
        pill(R.string.nav_briefing).assertIsSelected()
    }

    @Test
    fun selectedCategorySurvivesLeavingAndComingBack() {
        openArticles()
        tab("General").performClick()
        compose.waitForIdle()
        pill(R.string.nav_learn).performClick()
        compose.waitForIdle()
        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        // Al volver, la fila arranca en la categoría elegida (la captura la mostraba fuera de la pantalla).
        tab("General").assertIsSelected()
        assertTabFullyOnScreen("General")
    }
}
