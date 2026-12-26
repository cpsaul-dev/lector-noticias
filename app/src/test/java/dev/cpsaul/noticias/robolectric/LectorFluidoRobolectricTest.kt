package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.screens.READER_FIND_FIELD_TAG
import dev.cpsaul.noticias.ui.screens.READER_FIND_TAG
import dev.cpsaul.noticias.ui.screens.READER_MORE_TAG
import dev.cpsaul.noticias.ui.screens.ReaderBodies
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.ArticleFactCheckState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

private fun longBody(name: String) = (0 until 60).joinToString("\n\n") { p ->
    "Párrafo $p de $name. " + "Más texto para ocupar sitio en la pantalla. ".repeat(4)
}

/** 1.37.0: el lector solo prepara lo que se ve y no trabaja en páginas que aún no lees. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorFluidoRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private var active by mutableStateOf(true)
    private var verified = 0

    /** Uno por test: la posición de lectura de cada artículo se recuerda mientras dura el proceso. */
    private val articleId = "largo-${System.nanoTime()}"

    private fun show() {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = RobolectricDb.article(id = articleId, title = "Una noticia larga", body = longBody("la noticia")),
                    sourceName = "ORF.at",
                    timelineArticles = emptyList(),
                    aiState = ArticleAiState(),
                    factCheckState = ArticleFactCheckState(),
                    cloudAllowed = false,
                    showBackButton = true,
                    onBack = {},
                    onToggleBookmark = {},
                    onSummarize = {},
                    onQuickAction = {},
                    onAnalyzeContrast = {},
                    onStopAi = {},
                    onVerifyClaims = { verified++ },
                    onOpenUrl = {},
                    onShareArticle = {},
                    onSelectRelatedArticle = {},
                    isActive = active
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun soloSePreparanLosParrafosQueSeVen() {
        show()
        compose.onNodeWithText("Párrafo 0 de la noticia.", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Párrafo 40 de la noticia.", substring = true).assertCountEquals(0)
    }

    @Test
    fun buscarLlegaAUnParrafoQueAunNoEstabaPreparado() {
        show()
        compose.onNodeWithTag(READER_MORE_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(READER_FIND_TAG).performClick()
        compose.onNodeWithTag(READER_FIND_FIELD_TAG).performTextInput("Párrafo 40")
        compose.waitForIdle()
        compose.onNodeWithText("Párrafo 40 de la noticia.", substring = true).assertIsDisplayed()
    }

    @Test
    fun laPaginaVecinaNoPideVerificacionesHastaQueSeLee() {
        active = false
        show()
        assertEquals(0, verified)
        active = true
        compose.waitForIdle()
        assertEquals(1, verified)
    }

    @Test
    fun elTextoSePreparaUnaVezYSeRehaceSiCambia() {
        val article = RobolectricDb.article(id = "cuerpo", title = "Titular", body = "# Titular\n\nUno.\n\nDos.")
        val first = ReaderBodies.of(article)
        assertEquals(listOf("Uno.", "Dos."), first.blocks)
        assertSame(first, ReaderBodies.of(article.copy(isRead = true)))
        val changed = ReaderBodies.of(article.copy(contentMarkdown = "Uno.\n\nDos.\n\nTres."))
        assertNotSame(first, changed)
        assertEquals(3, changed.blocks.size)
    }

    @Test
    fun laPalabraQueSuenaNoCambiaElEstadoDeOtroArticulo() {
        val playing = PlaybackUiState(isPlaying = true, articleId = "a", totalItems = 9, activeL2Text = "Hola que tal")
        val next = playing.copy(spokenWordStart = 5, spokenWordEnd = 8, currentSentenceId = "p1")
        assertEquals(playing.forReader("b"), next.forReader("b"))
        assertSame(next, next.forReader("a"))
    }
}

/** 1.37.0: entrar, pasar de artículo y volver, con la app entera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class LectorNavegacionRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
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
                dao.upsertArticles((0 until 5).map { i ->
                    RobolectricDb.article(
                        id = "n$i",
                        title = TITLES[i],
                        body = longBody("n$i"),
                        publishedAt = now - i * 60_000L
                    )
                })
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val onScreen = SemanticsMatcher("dentro de la pantalla") {
        it.boundsInRoot.width > 1f && it.boundsInRoot.height > 1f && it.boundsInRoot.left < 1000f
    }

    private fun visible(text: String) = compose.onAllNodesWithText(text, substring = true).filterToOne(onScreen)

    private fun waitFor(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes()
            .any { it.boundsInRoot.width > 1f && it.boundsInRoot.left in 0f..1000f }
    }

    private fun isRead(id: String) = runBlocking { NewsDatabase.getInstance(context).newsDao().getArticleById(id)!!.isRead }

    /** La marca se escribe un momento después; el reloj de Robolectric hay que adelantarlo a mano. */
    private fun waitUntilRead(id: String) = compose.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        isRead(id)
    }

    @Test
    fun abrirPasarYVolver() {
        waitFor(TITLES[0])
        compose.onAllNodesWithContentDescription(context.getString(R.string.nav_feed)).onFirst().performClick()
        compose.waitForIdle()
        waitFor(TITLES[0])
        visible(TITLES[0]).performClick()
        waitFor("Párrafo 0 de n0.")
        // Las pestañas siguen montadas debajo, pero ni se ven ni las lee TalkBack.
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription(context.getString(R.string.nav_feed)).assertCountEquals(0)
        waitUntilRead("n0")

        compose.onRoot().performTouchInput { swipeLeft(startX = right - 60f, endX = left + 60f, durationMillis = 200) }
        waitFor("Párrafo 0 de n1.")
        waitUntilRead("n1")
        // El siguiente se prepara sin leerlo: no cuenta como leído.
        assertEquals(false, isRead("n2"))

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        visible(TITLES[2]).assertIsDisplayed()
        compose.onAllNodesWithText("Párrafo 1 de n1.", substring = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription(context.getString(R.string.nav_feed)).onFirst().assertIsDisplayed()
    }

    /**
     * 2.2.2: al tocar una noticia, la lista desaparecía justo un fotograma antes de empezar a moverse y se
     * veía como un parpadeo. Se dibuja la pantalla fotograma a fotograma: ninguno puede quedarse en blanco.
     */
    @Test
    fun alAbrirYAlVolverNingunFotogramaQuedaEnBlanco() {
        waitFor(TITLES[0])
        compose.onAllNodesWithContentDescription(context.getString(R.string.nav_feed)).onFirst().performClick()
        compose.waitForIdle()
        waitFor(TITLES[0])
        val atRest = inkOnScreen()

        compose.mainClock.autoAdvance = false
        visible(TITLES[0]).performClick()
        assertNoBlankFrame("abrir", atRest)
        compose.mainClock.autoAdvance = true
        waitFor("Párrafo 0 de n0.")
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertNoBlankFrame("volver", atRest)
        compose.mainClock.autoAdvance = true
    }

    private fun assertNoBlankFrame(step: String, atRest: Float) {
        val ink = (0 until 30).map {
            compose.mainClock.advanceTimeByFrame()
            inkOnScreen()
        }
        ink.forEachIndexed { i, value ->
            assertTrue("$step: fotograma $i casi en blanco ($value; en reposo $atRest)", value > atRest / 4)
        }
    }

    /** Parte de la pantalla que no es fondo liso. */
    private fun inkOnScreen(): Float {
        lateinit var bitmap: android.graphics.Bitmap
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            bitmap = android.graphics.Bitmap.createBitmap(view.width / 4, view.height / 4, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap).apply { scale(0.25f, 0.25f) })
        }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val background = pixels.asIterable().groupingBy { it }.eachCount().maxOf { it.value }
        return 1f - background.toFloat() / pixels.size
    }

    private companion object {
        val TITLES = listOf(
            "El Danubio crece en Linz", "Subida del alquiler en Graz", "Huelga de trenes en Tirol",
            "Nueva ley de datos europea", "Museo abre sala en Salzburgo"
        )
    }
}
