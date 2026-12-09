package dev.cpsaul.noticias.robolectric

import androidx.compose.ui.test.assertCountEquals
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
import androidx.compose.ui.test.onRoot
import dev.cpsaul.noticias.ui.screens.READER_LISTEN_TAG
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Lector (1.12.1): «Escuchar» abajo a la izquierda, a la altura del botón de IA, lee el artículo
 * completo como un pódcast y nunca abre la hoja. «Aprender» solo está en el menú del botón de IA.
 * Arriba ya no hay altavoz.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorEscucharAprenderRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private var listened = 0
    private var learningAudio = 0

    private fun show(learning: Boolean) {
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
                    showFloatingAiButton = false
                )
            }
        }
        compose.waitForIdle()
    }

    /** «Escuchar» tiene tamaño y está dentro de la pantalla (si no, no se puede tocar). */
    private fun assertListenOnScreen() {
        val node = compose.onNodeWithTag(READER_LISTEN_TAG).fetchSemanticsNode()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val b = node.boundsInRoot
        assertTrue(
            "Escuchar fuera de la pantalla: bounds=$b root=$root",
            b.width > 0f && b.height > 0f && b.bottom <= root.bottom + 1f && b.left >= root.left - 1f
        )
    }

    @Test
    fun escuchar_leeComoPodcast_sinAbrirLaHoja() {
        show(learning = true)
        assertListenOnScreen()
        compose.onNodeWithTag(READER_LISTEN_TAG).performClick()
        compose.waitForIdle()
        assertEquals(1, listened)
        assertEquals(0, learningAudio)
        compose.onAllNodesWithText("Aprender idiomas").assertCountEquals(0)
    }

    @Test
    fun conModoAprender_noHayBotonAprenderAparte_estaEnElMenuDeIa() {
        show(learning = true)
        // «Aprender» vive en el menú del botón de IA: abajo no se duplica (1.12.1).
        compose.onAllNodesWithContentDescription("Aprender idiomas").assertCountEquals(0)
        compose.onAllNodesWithText("Aprender").assertCountEquals(0)
    }

    @Test
    fun escuchar_aLaAlturaDelBotonDeIa() {
        show(learning = false)
        // 56 dp a 16 dp del borde inferior: mismo centro (44 dp) que el botón de IA de 60 dp a 14 dp.
        val b = compose.onNodeWithTag(READER_LISTEN_TAG).fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val density = compose.density.density
        val centerFromBottomDp = (root.bottom - b.center.y) / density
        assertTrue("centro a $centerFromBottomDp dp del borde", kotlin.math.abs(centerFromBottomDp - 44f) <= 2f)
    }

    @Test
    fun sinModoAprender_soloEscuchar_yArribaNoHayAltavoz() {
        show(learning = false)
        assertListenOnScreen()
        compose.onNodeWithText("Escuchar").assertExists()
        compose.onAllNodesWithContentDescription("Aprender idiomas").assertCountEquals(0)
        // La barra de arriba: volver, guardar, compartir y abrir el original; ningún «Escuchar» ni «Pausar».
        compose.onAllNodesWithContentDescription("Escuchar").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Pausar").assertCountEquals(0)
    }
}
