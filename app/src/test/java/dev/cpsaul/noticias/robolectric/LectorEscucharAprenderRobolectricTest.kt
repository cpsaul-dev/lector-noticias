package dev.cpsaul.noticias.robolectric

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.ArticleFactCheckState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import dev.cpsaul.noticias.ui.screens.READER_LISTEN_TAG
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Lector (1.12.3): «Escuchar» es un botón pequeño (48 dp, solo icono) a la izquierda del botón de IA,
 * en la misma fila. Lee el artículo completo como un pódcast y nunca abre la hoja. «Aprender» solo
 * está en el menú del botón de IA. Arriba no hay altavoz.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorEscucharAprenderRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private var listened = 0
    private var learningAudio = 0

    private fun show(learning: Boolean, aiButtonInReader: Boolean = true) {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = RobolectricDb.article(
                        id = "a1",
                        title = "Bisonherde in Polen aus Schlammloch gerettet",
                        body = "Eine Herde Wisente ist in Ostpolen in einem Schlammloch stecken geblieben.\n\nDie Feuerwehr half."
                    ),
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
                    onVerifyClaims = {},
                    onOpenUrl = {},
                    onShareArticle = {},
                    onSelectRelatedArticle = {},
                    learningPrefs = LearningPreferences(enabled = learning),
                    onPlayAudio = { learningAudio++ },
                    onListenArticle = { listened++ },
                    showFloatingAiButton = aiButtonInReader
                )
            }
        }
        compose.waitForIdle()
    }

    private fun listen() = compose.onNodeWithTag(READER_LISTEN_TAG)

    @Test
    fun escuchar_pequenoALaIzquierdaDelBotonDeIa_yCentradoConEl() {
        show(learning = false)
        val l = listen().fetchSemanticsNode().boundsInRoot
        val ai = compose.onNodeWithContentDescription("Asistente de lectura").fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        // Botón pequeño: 48 dp, solo icono, con «Escuchar» para TalkBack
        assertEquals(48f, l.width / d, 1f)
        assertEquals(48f, l.height / d, 1f)
        listen().assertContentDescriptionEquals("Escuchar")
        compose.onAllNodesWithText("Escuchar").assertCountEquals(0)
        // A la izquierda del botón de IA, en la misma fila y centrado con él
        assertTrue("Escuchar debe ir a la izquierda: $l vs $ai", l.right <= ai.left)
        assertEquals(ai.center.y, l.center.y, 2f * d)
    }

    @Test
    fun escuchar_leeComoPodcast_sinAbrirLaHoja() {
        show(learning = true)
        listen().performClick()
        compose.waitForIdle()
        assertEquals(1, listened)
        assertEquals(0, learningAudio)
        compose.onAllNodesWithText("Aprender idiomas").assertCountEquals(0)
    }

    @Test
    fun menuDeIaAbierto_escucharSeOculta() {
        show(learning = true)
        compose.onNodeWithContentDescription("Asistente de lectura").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(READER_LISTEN_TAG).assertCountEquals(0)
        // «Aprender» solo está en el menú de IA, no como botón aparte
        compose.onAllNodesWithContentDescription("Aprender idiomas").assertCountEquals(0)
    }

    @Test
    fun arribaNoHayAltavoz() {
        show(learning = false)
        compose.onAllNodesWithContentDescription("Pausar").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Escuchar").assertCountEquals(1)
    }
}
