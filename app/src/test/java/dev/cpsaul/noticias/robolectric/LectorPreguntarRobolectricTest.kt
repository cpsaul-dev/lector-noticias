package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.cpsaul.noticias.ai.AskStatus
import dev.cpsaul.noticias.ai.AskTurn
import dev.cpsaul.noticias.ai.WebAnswer
import dev.cpsaul.noticias.ai.WebAskStatus
import dev.cpsaul.noticias.ai.WebPage
import dev.cpsaul.noticias.ai.WebPoint
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.ui.screens.ASK_OUTSIDE_TAG
import dev.cpsaul.noticias.ui.screens.ASK_PANEL_TAG
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.screens.AskChatPanel
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.ArticleFactCheckState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * «Preguntar» (1.12.4). En la 1.12.0 la hoja estaba dentro del bloque de la ficha del medio y tocar
 * «Preguntar» no hacía nada. Ahora es un cuadro flotante a la izquierda del botón de IA: estos tests
 * tocan el botón de verdad, escriben y mandan la pregunta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorPreguntarRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()

    /** Conversación larga para ver que el cuadro no se sale de la pantalla y solo se desplazan las burbujas. */
    private val longTurns = List(5) { i ->
        AskTurn(
            "¿Pregunta número ${i + 1} sobre el plan de vivienda y quién lo critica?",
            AskStatus.ANSWERED,
            "El Partido Popular lo criticó el martes por la tarde y pidió que se retire antes del pleno de la semana que viene.",
            listOf("El PP lo criticó el martes por la tarde")
        )
    }

    private fun showReader(aiState: ArticleAiState = ArticleAiState()) {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = RobolectricDb.article(
                        id = "a1",
                        title = "El Gobierno aprueba el plan de vivienda",
                        body = "El Consejo de Ministros aprobó este martes el plan.\n\nEl PP lo criticó."
                    ),
                    sourceName = "Ejemplo",
                    timelineArticles = emptyList(),
                    aiState = aiState,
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
                    learningPrefs = LearningPreferences(enabled = false),
                    onAskQuestion = { asked += it },
                    showFloatingAiButton = true
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun tocarPreguntar_abreElCuadro_yMandaLaPregunta() {
        showReader()
        compose.onAllNodesWithTag(ASK_PANEL_TAG).assertCountEquals(0)
        compose.onNodeWithContentDescription("Asistente de lectura").performClick()
        compose.onNodeWithText("Preguntar").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(ASK_PANEL_TAG).assertExists()
        capture("80-preguntar-vacio")
        compose.onNode(hasSetTextAction()).performTextInput("¿Quién critica el plan?")
        compose.onNodeWithContentDescription("Preguntar").performClick()
        compose.waitForIdle()
        assertEquals(listOf("¿Quién critica el plan?"), asked)
    }

    @Test
    fun preguntaDeEjemplo_seMandaAlTocarla() {
        showReader()
        compose.onNodeWithContentDescription("Asistente de lectura").performClick()
        compose.onNodeWithText("Preguntar").performClick()
        compose.onNodeWithText("¿Por qué ha pasado?").performClick()
        compose.waitForIdle()
        assertEquals(listOf("¿Por qué ha pasado?"), asked)
    }

    @Test
    fun cerrar_quitaElCuadro() {
        showReader()
        compose.onNodeWithContentDescription("Asistente de lectura").performClick()
        compose.onNodeWithText("Preguntar").performClick()
        compose.onNodeWithContentDescription("Cerrar «Preguntar»").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(ASK_PANEL_TAG).assertCountEquals(0)
    }

    /**
     * 1.12.5 (Saúl: «se ve cortado y solapado»). En un móvil de 360 dp el cuadro iba a la izquierda del
     * botón de IA y se quedaba en unos 250 dp. Ahora ocupa el ancho (menos los márgenes) y queda encima del
     * botón, sin taparlo.
     */
    @Test
    fun cuadro_aTodoElAncho_yEncimaDelBotonDeIa() {
        showReader()
        compose.onNodeWithContentDescription("Asistente de lectura").performClick()
        compose.onNodeWithText("Preguntar").performClick()
        compose.waitForIdle()
        val panel = compose.onNodeWithTag(ASK_PANEL_TAG).fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithContentDescription("Asistente de lectura").fetchSemanticsNode().boundsInRoot
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        assertTrue("el cuadro mide ${panel.width / density} dp", panel.width / density >= 320f)
        assertTrue("el cuadro tapa el botón de IA", panel.bottom <= button.top)
        // Las preguntas de ejemplo caben enteras
        compose.onNodeWithText("¿Quién está implicado?").assertExists()
        capture("82-preguntar-ancho")
    }

    /** El botón de IA fijo (lector en páginas) abre el cuadro a través del estado. */
    @Test
    fun peticionDelBotonFijo_abreElCuadro() {
        showReader(ArticleAiState(askPanelRequest = true))
        compose.onNodeWithTag(ASK_PANEL_TAG).assertExists()
    }

    @Test
    fun conversacion_enBurbujas_conNoLoDiceYError() {
        compose.setContent {
            PulsoTheme {
                AskChatPanel(
                    turns = listOf(
                        AskTurn("¿Quién critica el plan?", AskStatus.ANSWERED, "El PP lo criticó.", listOf("El PP lo criticó el martes por la tarde")),
                        AskTurn("¿Cuánto cuesta?", AskStatus.NOT_IN_TEXT)
                    ),
                    pending = null,
                    error = "ChatGPT: no has iniciado sesión. Hazlo en Ajustes › IA.",
                    originLabel = null,
                    onSend = { asked += it },
                    onClose = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("El artículo no lo dice.").assertExists()
        compose.onNodeWithText("[1] «El PP lo criticó el martes por la tarde»").assertExists()
        compose.onNodeWithText("ChatGPT: no has iniciado sesión. Hazlo en Ajustes › IA.").assertExists()
        capture("81-preguntar-conversacion")
        // Se puede seguir conversando
        compose.onNode(hasSetTextAction()).performTextInput("¿Y por qué?")
        compose.onNodeWithContentDescription("Preguntar").performClick()
        assertEquals(listOf("¿Y por qué?"), asked)
    }

    /**
     * 1.12.6: el cuadro ya no va estrecho a la izquierda del botón de IA (se cortaba y se solapaba).
     * Ahora va a lo ancho, encima del botón, sin tocarlo y sin salirse de la pantalla aunque la
     * conversación sea larga; el campo para preguntar sigue a la vista.
     */
    @Test
    fun cuadroLargo_vaEncimaDelBotonDeIa_sinSalirseNiSolaparse() {
        showReader(ArticleAiState(askPanelRequest = true, askTurns = longTurns))
        compose.waitForIdle()
        val root = compose.onRoot().getBoundsInRoot()
        val panel = compose.onNodeWithTag(ASK_PANEL_TAG).getBoundsInRoot()
        val aiButton = compose.onNodeWithContentDescription("Asistente de lectura").getBoundsInRoot()
        assertTrue("El cuadro tapa el botón de IA: $panel / $aiButton", panel.bottom <= aiButton.top)
        assertTrue("El cuadro se sale por arriba: $panel", panel.top >= root.top)
        assertTrue("El cuadro se sale por los lados: $panel", panel.left >= root.left && panel.right <= root.right)
        // Aprovecha el ancho: mucho más que los 254 dp que tenía a la izquierda del botón en 360 dp.
        assertTrue("El cuadro sigue estrecho: ${panel.right - panel.left}", (panel.right - panel.left) >= 320.dp)
        // El campo y el botón de enviar quedan dentro del cuadro, a la vista
        val field = compose.onNode(hasSetTextAction()).getBoundsInRoot()
        assertTrue("El campo queda fuera del cuadro: $field / $panel", field.bottom <= panel.bottom && field.top >= panel.top)
        capture("83-preguntar-conversacion-larga")
    }

    /** 2.3.0: el interruptor está en el cuadro y lo de fuera sale en su burbuja, con cita y enlace. */
    @Test
    fun buscarTambienFuera_interruptorYBurbujaAparte() {
        val page = WebPage("https://www.ine.es/a", "ine.es", "Hipotecas", "…")
        var outside by mutableStateOf(false)
        val opened = mutableListOf<String>()
        compose.setContent {
            PulsoTheme {
                AskChatPanel(
                    turns = listOf(
                        AskTurn(
                            "¿Cuántas hipotecas se firman?", AskStatus.NOT_IN_TEXT,
                            web = WebAnswer(
                                WebAskStatus.ANSWERED,
                                listOf(WebPoint("En octubre se firmaron 42.100 hipotecas.", "En octubre se firmaron 42.100 hipotecas sobre viviendas", page)),
                                dropped = 1
                            )
                        )
                    ),
                    pending = null, error = null, originLabel = null, onSend = { asked += it }, onClose = {},
                    outside = outside, onSetOutside = { outside = it }, onOpenUrl = { opened += it }
                )
            }
        }
        compose.onNodeWithTag(ASK_OUTSIDE_TAG).assertIsOff().performClick()
        compose.onNodeWithTag(ASK_OUTSIDE_TAG).assertIsOn()
        compose.onNodeWithText("Fuera del artículo").assertExists()
        compose.onNodeWithText("Solo lo cuenta una fuente.").assertExists()
        capture("84-preguntar-fuera")
        compose.onNodeWithText("ine.es").performScrollTo().performClick()
        compose.onNodeWithText("Ver en Google").performScrollTo().performClick()
        assertEquals("https://www.ine.es/a", opened.first())
        assertTrue(opened.last().startsWith("https://www.google.com/search?q="))
    }

    /** Mientras se busca fuera no se manda otra pregunta. */
    @Test
    fun buscandoFuera_seVeYNoSeMandaOtra() {
        compose.setContent {
            PulsoTheme {
                AskChatPanel(
                    turns = listOf(AskTurn("¿Cuánto cuesta?", AskStatus.NOT_IN_TEXT)),
                    pending = null, error = null, originLabel = null, onSend = { asked += it }, onClose = {},
                    outside = true, outsidePending = true
                )
            }
        }
        compose.onNodeWithText("Buscando fuera del artículo…").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("¿Y por qué?")
        compose.onNodeWithContentDescription("Preguntar").assertIsNotEnabled()
        assertTrue(asked.isEmpty())
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = runCatching { compose.onRoot().captureToImage().asAndroidBitmap() }.getOrNull() ?: return
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(dir, "$name.png").length() > 0)
    }
}
