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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Lector (1.10.1): dos botones separados abajo a la izquierda. «Escuchar» lee el artículo completo
 * como un pódcast y nunca abre la hoja; «Aprender» (solo con el modo aprender) abre la hoja
 * «Aprender idiomas». Arriba ya no hay altavoz.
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

    @Test
    fun escuchar_leeComoPodcast_sinAbrirLaHoja() {
        show(learning = true)
        compose.onNodeWithText("Escuchar").performClick()
        compose.waitForIdle()
        assertEquals(1, listened)
        assertEquals(0, learningAudio)
        compose.onAllNodesWithText("Aprender idiomas").assertCountEquals(0)
    }

    @Test
    fun aprender_abreLaHoja_conSuPropioEscuchar() {
        show(learning = true)
        compose.onNodeWithContentDescription("Aprender idiomas").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("CÓMO ESCUCHAR").assertExists()
        assertEquals(0, listened)
    }

    @Test
    fun sinModoAprender_soloEscuchar_yArribaNoHayAltavoz() {
        show(learning = false)
        compose.onNodeWithText("Escuchar").assertExists()
        compose.onAllNodesWithContentDescription("Aprender idiomas").assertCountEquals(0)
        // La barra de arriba: volver, guardar, compartir y abrir el original; ningún «Escuchar» ni «Pausar».
        compose.onAllNodesWithContentDescription("Escuchar").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Pausar").assertCountEquals(0)
    }
}
