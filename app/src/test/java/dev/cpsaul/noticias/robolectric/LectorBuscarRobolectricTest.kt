package dev.cpsaul.noticias.robolectric

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.screens.READER_DISPLAY_TAG
import dev.cpsaul.noticias.ui.screens.READER_FIND_COUNT_TAG
import dev.cpsaul.noticias.ui.screens.READER_FIND_FIELD_TAG
import dev.cpsaul.noticias.ui.screens.READER_FIND_TAG
import dev.cpsaul.noticias.ui.screens.READER_MORE_TAG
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
 * Lector 1.21.0: la lupa busca dentro del texto (sin mayúsculas ni tildes, «2 de 3» y saltos) y
 * «Aa» cambia el tamaño del texto y el tema sin salir del artículo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorBuscarRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private var scale = 1f
    private var theme = ThemeMode.SYSTEM

    private fun show() {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = RobolectricDb.article(
                        id = "f1",
                        title = "La Feuerwehr rescata una manada",
                        body = "La Feuerwehr llegó pronto.\n\n" + "Relleno del artículo. ".repeat(80) +
                            "\n\nDespués, la FEUERWEHR se fue.\n\n- La feuerwehr dio las gracias"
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
                    onSetTextScale = { scale = it },
                    themeMode = theme,
                    onSetThemeMode = { theme = it }
                )
            }
        }
        compose.waitForIdle()
    }

    /** 1.29: «Buscar en el artículo» está dentro de «Más». */
    private fun openFind() {
        compose.onNodeWithTag(READER_MORE_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(READER_FIND_TAG).performClick()
    }

    @Test
    fun laLupaCuentaLasCoincidenciasDelTextoYSalta() {
        show()
        openFind()
        compose.onNodeWithTag(READER_FIND_FIELD_TAG).performTextInput("feuerwehr")
        compose.waitForIdle()
        // El titular no cuenta: se busca en el cuerpo (tres veces, con distintas mayúsculas y en una lista).
        compose.onNodeWithTag(READER_FIND_COUNT_TAG).assertTextEquals("1 de 3")
        compose.onNodeWithContentDescription("Siguiente coincidencia").performClick()
        compose.onNodeWithTag(READER_FIND_COUNT_TAG).assertTextEquals("2 de 3")
        compose.onNodeWithContentDescription("Coincidencia anterior").performClick()
        compose.onNodeWithContentDescription("Coincidencia anterior").performClick()
        compose.onNodeWithTag(READER_FIND_COUNT_TAG).assertTextEquals("3 de 3")
    }

    @Test
    fun sinCoincidenciasLoDiceYCerrarVuelveALaBarra() {
        show()
        openFind()
        compose.onNodeWithTag(READER_FIND_FIELD_TAG).performTextInput("Wisente")
        compose.waitForIdle()
        compose.onNodeWithTag(READER_FIND_COUNT_TAG).assertTextEquals("Sin resultados")
        compose.onNodeWithContentDescription("Cerrar la búsqueda").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(READER_FIND_FIELD_TAG).assertCountEquals(0)
        compose.onNodeWithTag(READER_MORE_TAG).assertExists()
    }

    @Test
    fun aaCambiaElTamanoYElTema() {
        show()
        compose.onNodeWithTag(READER_DISPLAY_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("115\u00A0%").performClick()
        compose.onNodeWithText("Oscuro").performClick()
        compose.waitForIdle()
        assertEquals(1.15f, scale, 0.001f)
        assertEquals(ThemeMode.DARK, theme)
    }
}
