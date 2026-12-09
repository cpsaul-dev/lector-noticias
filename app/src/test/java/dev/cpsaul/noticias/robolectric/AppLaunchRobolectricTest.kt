package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * La app entera arrancada con Robolectric (Activity, Compose, Room, WorkManager y el conector de
 * AiHub sin AiHub instalada): debe abrir sin fallos y dejar moverse por Edición, Artículos,
 * Aprender, Buscar y un artículo. Hay una fuente y un artículo de prueba, así no sincroniza por red.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppLaunchRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val articleTitle = "Robolectric prueba el lector de Pulse"

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            // Robolectric crea una app nueva por test: los singletons de Room no deben sobrevivir.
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
                dao.upsertFeed(RobolectricDb.feed())
                dao.upsertArticles(
                    listOf(
                        RobolectricDb.article(
                            id = "smoke-1",
                            title = articleTitle,
                            body = "Este artículo existe solo para el test de arranque. Comprueba que el lector se abre sin fallos.\n\nSegundo párrafo.",
                            publishedAt = System.currentTimeMillis()
                        )
                    )
                )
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

    /** Botón de la píldora: lleva el nombre como descripción; el texto solo se ve en el elegido. */
    private fun pill(id: Int) = compose.onAllNodesWithContentDescription(text(id)).onFirst()

    @Test
    fun appOpensAndMainSectionsRender() {
        compose.waitForIdle()
        pill(R.string.nav_briefing).assertExists()

        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(articleTitle).onFirst().assertExists()

        pill(R.string.nav_learn).performClick()
        compose.waitForIdle()
        pill(R.string.nav_learn).assertIsDisplayed()
    }

    @Test
    fun searchScreenOpensFromHeaderIcon() {
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription(text(R.string.search_open)).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(text(R.string.nav_search)).onFirst().assertExists()
    }

    @Test
    fun articleOpensInTheReader() {
        compose.waitForIdle()
        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(articleTitle).onFirst().performClick()
        compose.waitForIdle()
        // El cuerpo del lector (texto sin fusionar, como lo pinta MarkdownArticleBody).
        compose.onAllNodesWithText("Comprueba que el lector se abre sin fallos", substring = true, useUnmergedTree = true)
            .onFirst()
            .assertExists()
    }

    /** «Escuchar» (abajo a la izquierda del lector) carga el artículo en el reproductor (1.9.0). */
    @Test
    fun listenButtonLoadsTheArticleInThePlayer() {
        compose.waitForIdle()
        pill(R.string.nav_feed).performClick()
        compose.waitForIdle()
        // El título sale también en Portada (página de al lado, fuera de la pantalla): se toca el que se ve.
        val titles = compose.onAllNodesWithText(articleTitle)
        val width = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().boundsInRoot.right
        val nodes = titles.fetchSemanticsNodes()
        val visible = nodes.indexOfFirst { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width }
        org.junit.Assert.assertTrue("Ningún título en pantalla: ${nodes.map { it.boundsInRoot }}", visible >= 0)
        titles[visible].performClick()
        compose.waitForIdle()
        // Ya en el lector: su cuerpo se ve en pantalla (no el resumen de otra página).
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Segundo párrafo", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
                .any { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width }
        }
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(dev.cpsaul.noticias.ui.screens.READER_LISTEN_TAG).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(dev.cpsaul.noticias.ui.screens.READER_LISTEN_TAG).assertIsDisplayed().performClick()
        // El minirreproductor aparece con sus controles: la lectura de este artículo está cargada.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription(text(R.string.audio_next)).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
