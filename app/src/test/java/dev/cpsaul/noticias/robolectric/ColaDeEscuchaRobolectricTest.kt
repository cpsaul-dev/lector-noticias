package dev.cpsaul.noticias.robolectric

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

/** 2.1.0: la hoja de la cola, en claro y en oscuro. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h640dp-xxhdpi")
class HojaDeColaRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(dark: Boolean) {
        val removed = mutableListOf<String>()
        compose.setContent {
            PulsoTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    ListenQueueContent(
                        current = "El Danubio crece en Linz tras tres días de lluvia",
                        isPlaying = true,
                        queue = listOf(
                            QueuedArticle("a", "Huelga de trenes en Tirol", "Der Standard"),
                            QueuedArticle("b", "Nueva ley de datos europea: qué cambia para las empresas y para los usuarios desde enero", "El País")
                        ),
                        onToggle = {},
                        onPlay = {},
                        onMoveUp = {},
                        onRemove = { removed += it },
                        onClear = {},
                        controls = dev.cpsaul.noticias.ui.components.ListenControls(
                            speechRate = 1f,
                            sleepTimer = dev.cpsaul.noticias.learning.audio.SleepTimer.Minutes(30),
                            onPrevious = {}, onNext = {}, onSetSpeed = {}, onSetSleepTimer = {}
                        )
                    )
                }
            }
        }
        val context: Context = ApplicationProvider.getApplicationContext()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File(File("build/capturas-interfaz").apply { mkdirs() }, "escucha-cola-${if (dark) "oscuro" else "claro"}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithContentDescription(context.getString(R.string.listen_queue_remove_named, "Huelga de trenes en Tirol")).performClick()
        assertEquals(listOf("a"), removed)
    }

    @Test
    fun claro() = show(dark = false)

    @Test
    fun oscuro() = show(dark = true)
}

/** 2.1.0: los controles siguen al salir del artículo que suena, y la cola, con la app entera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class ColaDeEscuchaRobolectricTest {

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
                dao.upsertArticles(TITLES.mapIndexed { i, title ->
                    RobolectricDb.article(
                        id = "n$i",
                        title = title,
                        body = (0 until 30).joinToString("\n\n") { p -> "Párrafo $p de n$i. " + "Más texto para ocupar sitio en la pantalla. ".repeat(4) },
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

    private fun openArticles() {
        waitFor(TITLES[0])
        compose.onAllNodesWithContentDescription(string(R.string.nav_feed)).onFirst().performClick()
        compose.waitForIdle()
        waitFor(TITLES[0])
    }

    private fun open(index: Int) {
        card(TITLES[index]).performClick()
        waitFor("Párrafo 0 de n$index.")
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** Robolectric no tiene voz: se marca como sonando lo que la app ha cargado. */
    private fun listen(index: Int) {
        compose.onNodeWithTag(READER_LISTEN_TAG).performClick()
        waitLoaded("n$index")
        @Suppress("UNCHECKED_CAST")
        val state = LearningAudioController::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(controller) as MutableStateFlow<PlaybackUiState>
        state.update { it.copy(isPlaying = true, currentIndex = 12) }
        compose.waitForIdle()
    }

    private fun waitLoaded(id: String) = compose.waitUntil(5_000) { controller.state.value.let { it.articleId == id && it.totalItems > 0 } }

    private fun finishPlaying() {
        val more = controller.onArticleFinished!!.invoke(controller.state.value)
        assertTrue("Tenía que seguir otro artículo", more)
        compose.waitForIdle()
    }

    private fun queueFromCard(index: Int) {
        card(TITLES[index]).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.listen_queue_add)).performClick()
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val bitmap = compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        val file = File(File("build/capturas-interfaz").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun losControlesSiguenAlSalirDelArticulo() {
        openArticles()
        open(0)
        compose.onAllNodesWithTag(NOW_PLAYING_TAG).assertCountEquals(0)
        listen(0)
        // En su propio artículo está la píldora de siempre, no la barra.
        compose.onAllNodesWithTag(NOW_PLAYING_TAG).assertCountEquals(0)
        back()
        barShows(TITLES[0])
        shot("escucha-articulos")

        // En otro artículo también, y tocarla vuelve al que suena.
        open(1)
        barShows(TITLES[0])
        shot("escucha-otro-articulo")
        compose.onNodeWithTag(NOW_PLAYING_TAG).performClick()
        waitFor("Párrafo 0 de n0.")
        compose.waitForIdle()
        compose.onAllNodesWithTag(NOW_PLAYING_TAG).assertCountEquals(0)
        back()

        // En Perfil, abajo, sin tapar nada.
        compose.onAllNodesWithContentDescription(string(R.string.nav_profile)).onFirst().performClick()
        compose.waitForIdle()
        barShows(TITLES[0])
        shot("escucha-perfil")
        back()

        compose.onNodeWithContentDescription(string(R.string.listen_close)).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(NOW_PLAYING_TAG).assertCountEquals(0)
        assertEquals(0, controller.state.value.totalItems)
    }

    @Test
    fun laColaSuenaEnOrdenYLuegoSigueLaLista() {
        openArticles()
        open(0)
        listen(0)
        back()
        queueFromCard(3)
        // Desde el lector, «Escuchar» pregunta si ahora o a la cola.
        open(2)
        compose.onNodeWithTag(READER_LISTEN_TAG).performClick()
        compose.waitForIdle()
        shot("escucha-ahora-o-cola")
        compose.onNodeWithText(string(R.string.listen_queue_add)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("n3", "n2"), viewModel.uiState.value.listenQueue)
        assertEquals("n0", controller.state.value.articleId)

        compose.onNodeWithContentDescription(string(R.string.listen_queue_open)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.listen_queue_hint)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.listen_queue_move_up, TITLES[2])).performClick()
        compose.waitForIdle()
        assertEquals(listOf("n2", "n3"), viewModel.uiState.value.listenQueue)
        back()

        finishPlaying()
        waitLoaded("n2")
        // Sigue abierto el artículo que se leía, que ahora es el que suena.
        waitFor("Párrafo 0 de n2.")
        back()
        barShows(TITLES[2])
        finishPlaying()
        waitLoaded("n3")
        // Vacía la cola, vuelve a la lista por donde iba (n1), y no repite n2 ni n3.
        finishPlaying()
        waitLoaded("n1")
        finishPlaying()
        waitLoaded("n4")
    }

    @Test
    fun siLeesOtroArticuloLaPaginaNoCambiaAlPasarElAudio() {
        openArticles()
        open(0)
        listen(0)
        back()
        open(3)
        finishPlaying()
        waitLoaded("n1")
        compose.waitForIdle()
        waitFor("Párrafo 0 de n3.")
        barShows(TITLES[1])
    }

    @Test
    fun laColaSePuedeEmpezarSinNadaSonando() {
        openArticles()
        queueFromCard(1)
        barShows(TITLES[1])
        compose.onNodeWithContentDescription(string(R.string.audio_play)).performClick()
        waitLoaded("n1")
        assertEquals(emptyList<String>(), viewModel.uiState.value.listenQueue)
    }

    private companion object {
        val TITLES = listOf(
            "El Danubio crece en Linz tras tres días de lluvia", "Subida del alquiler en Graz", "Huelga de trenes en Tirol",
            "Nueva ley de datos europea", "Museo abre sala en Salzburgo"
        )
    }
}
