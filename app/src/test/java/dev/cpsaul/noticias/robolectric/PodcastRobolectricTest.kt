package dev.cpsaul.noticias.robolectric

import android.app.Notification
import dev.cpsaul.noticias.learning.audio.LearningPlaybackService
import dev.cpsaul.noticias.learning.audio.ListeningSession
import dev.cpsaul.noticias.learning.audio.SleepTimer
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.learning.audio.LearningAudioController
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.ui.components.NOW_PLAYING_TAG
import dev.cpsaul.noticias.ui.components.ListenQueueContent
import dev.cpsaul.noticias.ui.components.QueuedArticle
import dev.cpsaul.noticias.ui.screens.READER_LISTEN_TAG
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.viewmodel.NewsViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 2.11.0: el pódcast de noticias, con la app entera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class PodcastRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun forgetViewModelApplication() {
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }
            .set(null, null)
    }

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            forgetViewModelApplication()
            listOf(NewsDatabase::class.java, dev.cpsaul.noticias.learning.data.LearningDatabase::class.java).forEach { type ->
                runCatching { type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }
            }
            WorkManagerTestInitHelper.initializeTestWorkManager(
                context,
                Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).setExecutor(SynchronousExecutor()).build()
            )
            RobolectricDb.skipRecipeSeed()
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                dao.upsertFeed(RobolectricDb.feed())
                val now = System.currentTimeMillis()
                dao.upsertArticles(listOf(RobolectricDb.article(
                    id = "de",
                    title = "Die Regierung hat sich auf das neue Budget geeinigt",
                    body = "Die Regierung hat sich geeinigt und das ist nicht der letzte Schritt. ".repeat(10),
                    publishedAt = now + 60_000L
                )) + TITLES.mapIndexed { i, title ->
                    RobolectricDb.article(
                        id = "n$i",
                        title = title,
                        body = (0 until 30).joinToString("\n\n") { p -> "Párrafo $p de n$i. " + "Es un texto para la prueba y no dice más que lo que ves en la pantalla. ".repeat(3) },
                        publishedAt = now - i * 60_000L
                    )
                })
            }
        }

        override fun after() = forgetViewModelApplication()
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val viewModel get() = ViewModelProvider(compose.activity)[NewsViewModel::class.java]

    private val controller: LearningAudioController
        get() = NewsViewModel::class.java.getDeclaredField("audioController").apply { isAccessible = true }
            .get(viewModel) as LearningAudioController

    private val onScreen = SemanticsMatcher("dentro de la pantalla") {
        it.boundsInRoot.width > 1f && it.boundsInRoot.height > 1f && it.boundsInRoot.left in 0f..1000f
    }

    private fun string(id: Int) = context.getString(id)

    private fun waitFor(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().any { onScreen.matches(it) }
    }

    private fun card(title: String) = compose.onAllNodesWithText(title, substring = true)
        .filterToOne(onScreen and !hasAnyAncestor(hasTestTag(NOW_PLAYING_TAG)))

    private fun barShows(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text, substring = true) and hasTestTag(NOW_PLAYING_TAG)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitLoaded(id: String) = compose.waitUntil(5_000) { controller.state.value.let { it.articleId == id && it.totalItems > 0 } }

    /** Robolectric no tiene voz: se marca como sonando lo que la app ha cargado. */
    private fun pretendPlaying(index: Int = 0) {
        @Suppress("UNCHECKED_CAST")
        val state = LearningAudioController::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(controller) as MutableStateFlow<PlaybackUiState>
        state.update { it.copy(isPlaying = true, currentIndex = index) }
        compose.waitForIdle()
    }

    private fun spoken(): List<String> {
        @Suppress("UNCHECKED_CAST")
        val items = LearningAudioController::class.java.getDeclaredField("playlist").apply { isAccessible = true }
            .get(controller) as List<dev.cpsaul.noticias.learning.audio.BilingualPlaylistItem>
        return items.map { it.l2Text }
    }

    private fun shot(name: String) {
        val bitmap = compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureToImage().asAndroidBitmap()
        val file = File(File("build/capturas-interfaz").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openArticles() {
        waitFor(TITLES[0])
        compose.onAllNodesWithContentDescription(string(R.string.nav_feed)).onFirst().performClick()
        compose.waitForIdle()
        waitFor(TITLES[0])
    }

    private fun choose(option: Int) {
        compose.onAllNodesWithContentDescription(string(R.string.podcast_listen)).filterToOne(onScreen).performClick()
        compose.waitForIdle()
        if (option == R.string.podcast_full) shot("podcast-menu")
        compose.onNodeWithText(string(option)).performClick()
        compose.waitForIdle()
    }

    private fun finishPlaying(expectMore: Boolean = true) {
        assertEquals(expectMore, controller.onArticleFinished!!.invoke(controller.state.value))
        compose.waitForIdle()
    }

    @Test
    fun lasNoticiasCompletasSuenanSeguidasYSoloEnTuIdioma() {
        openArticles()
        shot("podcast-articulos")
        choose(R.string.podcast_full)
        waitLoaded("n0")
        assertEquals(listOf("n1", "n2", "n3", "n4"), viewModel.uiState.value.listenQueue)
        assertTrue("Primero, el medio y el titular: ${spoken().take(3)}", spoken()[0].startsWith("De ") && spoken()[1] == TITLES[0] + ".")
        assertTrue("Y luego el texto", spoken()[2].startsWith("Párrafo 0 de n0"))
        pretendPlaying(4)
        barShows(TITLES[0])
        shot("podcast-barra")

        compose.onNodeWithContentDescription(string(R.string.listen_queue_open)).performClick()
        compose.waitForIdle()
        shot("podcast-hoja")
        compose.onNodeWithText(string(R.string.podcast_sleep_end)).performClick()
        compose.waitForIdle()
        assertEquals(SleepTimer.EndOfNews, viewModel.uiState.value.sleepTimer)
        compose.onNodeWithText("1.25×").performClick()
        assertEquals(1.25f, controller.state.value.speechRate)

        // Con «Al acabar esta noticia» no sigue; después, sí.
        finishPlaying(expectMore = false)
        assertEquals(null, viewModel.uiState.value.sleepTimer)
        finishPlaying()
        waitLoaded("n1")
        compose.waitUntil(5_000) { viewModel.uiState.value.articles.first { it.id == "n0" }.isRead }

        // Anterior: al principio de esta si ya va avanzada; si no, a la de antes.
        pretendPlaying(5)
        compose.runOnUiThread { viewModel.playPreviousNews() }
        assertEquals("n1", controller.state.value.articleId)
        assertEquals(0, controller.state.value.currentIndex)
        compose.runOnUiThread { viewModel.playPreviousNews() }
        waitLoaded("n0")
        assertEquals(listOf("n1", "n2", "n3", "n4"), viewModel.uiState.value.listenQueue)
    }

    @Test
    fun losTitularesDeUnaCategoria() {
        openArticles()
        choose(R.string.podcast_headlines)
        waitLoaded("portada-audio")
        assertTrue("Sin la alemana", spoken().none { it.contains("Regierung") })
        assertTrue(spoken().first().startsWith(string(R.string.podcast_headlines)))
        pretendPlaying(1)
        barShows(string(R.string.podcast_headlines))
        compose.onNodeWithContentDescription(string(R.string.listen_queue_next)).performClick()
        assertTrue(spoken()[controller.state.value.currentIndex].startsWith("Noticia 2 de 5"))
    }

    @Test
    fun losMandosFueraDeLaAppYSeguirConLaPantallaCerrada() {
        openArticles()
        choose(R.string.podcast_full)
        waitLoaded("n0")
        pretendPlaying(4)
        LearningPlaybackService.start(context)
        val service = Robolectric.buildService(LearningPlaybackService::class.java).create().startCommand(0, 1)
        val shadow = shadowOf(service.get())
        fun notification(): Notification = shadow.lastForegroundNotification
        fun text() = notification().extras.getString(Notification.EXTRA_TITLE)
        assertEquals(TITLES[0], text())
        assertEquals(3, notification().actions.size)

        compose.runOnUiThread { controller.pause() }
        compose.waitForIdle()
        assertEquals("En pausa se queda, para seguir desde ahí", string(R.string.audio_play), notification().actions[1].title)

        // La pantalla se cierra mientras suena: la siguiente noticia llega igual.
        pretendPlaying(4)
        val session = ListeningSession.get(context)
        compose.activityRule.scenario.close()
        assertTrue("Es la misma escucha", session === ListeningSession.get(context))
        assertTrue(session.controller.onArticleFinished!!.invoke(session.controller.state.value))
        val limit = System.currentTimeMillis() + 5_000
        while (session.controller.state.value.articleId != "n1" && System.currentTimeMillis() < limit) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertEquals("n1", session.controller.state.value.articleId)
        assertEquals(TITLES[1], text())
        session.close()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Al cerrar, se quita", shadow.isStoppedBySelf)
        service.destroy()
    }

    private companion object {
        val TITLES = listOf(
            "El Danubio crece en Linz tras tres días de lluvia", "Subida del alquiler en Graz", "Huelga de trenes en Tirol",
            "Nueva ley de datos europea", "Museo abre sala en Salzburgo"
        )
    }
}
