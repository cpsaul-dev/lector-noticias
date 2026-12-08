package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import dev.cpsaul.noticias.ai.ActionKind
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.learning.engine.KaraokeMode
import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import dev.cpsaul.noticias.ui.screens.BimodalMiniPlayerStrip
import dev.cpsaul.noticias.ui.screens.ComprehensionSectionCard
import dev.cpsaul.noticias.ui.screens.FloatingAiActionHub
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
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
 * Lector más simple (1.7.0): el menú de IA con tres acciones, el cierre de la lectura sin rojo y las
 * herramientas de escucha en el reproductor. Captura cada estado en `build/capturas-interfaz/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class LectorSimplificadoRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    // ---------- Menú de IA (1e) ----------

    @Test
    fun menuIa_tresAccionesDeIa_sinAprender() {
        showHub()
        capture("70-menu-ia")
        listOf("Resumen", "Traducir", "Verificar").forEach { compose.onNodeWithText(it).assertExists() }
        // Aprender ya no es una acción de IA; ni etiquetas largas ni «omite» (G13)
        listOf("Aprender", "Contexto", "Contraste", "Fuentes y qué omite", "Matriz de cobertura", "Resumen ejecutivo")
            .forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun menuIa_verificar_abreSusCuatroOpcionesYVuelve() {
        val actions = mutableListOf<String>()
        showHub(
            onQuickAction = { actions += it.name },
            onAnalyzeContrast = { actions += "contraste" },
            onCheckFactCheckers = { actions += "verificadores" }
        )
        compose.onNodeWithText("Verificar").performClick()
        capture("71-menu-ia-verificar")
        listOf("Atrás", "Contexto", "Fuentes de este texto", "Contraste de fuentes", "Verificadores")
            .forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Verificadores").performClick()
        assertEquals(listOf("verificadores"), actions)
    }

    @Test
    fun menuIa_atras_vuelveALasTresAcciones() {
        showHub()
        compose.onNodeWithText("Verificar").performClick()
        compose.onNodeWithText("Atrás").performClick()
        compose.onNodeWithText("Resumen").assertExists()
        compose.onAllNodesWithText("Verificadores").assertCountEquals(0)
    }

    // ---------- Cierre de la lectura (1d) ----------

    private val question = ComprehensionQuestion(
        question = "¿Cuándo vota el Bundestag?",
        options = listOf("En marzo", "En mayo"),
        correctIndex = 0,
        evidenceSpan = "Der Bundestag stimmt im März darüber ab."
    )

    @Test
    fun cierre_hasTerminado_conLasDosFilas() {
        var review = 0
        setContent {
            ComprehensionSectionCard(
                questions = emptyList(),
                isLoading = false,
                onGenerate = {},
                lookedUpCount = 3,
                onReviewLookedUp = { review++ }
            )
        }
        capture("72-cierre-lectura")
        compose.onNodeWithText("Has terminado").assertExists()
        compose.onNodeWithText("Comprueba tu lectura").assertExists()
        compose.onNodeWithText("Generar 2 preguntas").assertExists()
        compose.onNodeWithText("Repasa las 3 palabras que buscaste").performClick()
        assertEquals(1, review)
    }

    @Test
    fun cierre_generando_soloElGiroEnElBoton() {
        setContent { ComprehensionSectionCard(questions = emptyList(), isLoading = true, onGenerate = {}) }
        compose.onAllNodesWithText("Generar 2 preguntas").assertCountEquals(0)
        compose.onNodeWithText("Comprueba tu lectura").assertExists()
    }

    @Test
    fun cierre_respuesta_seFijaYDiceCualEsLaCorrecta() {
        setContent { ComprehensionSectionCard(questions = listOf(question), isLoading = false, onGenerate = {}) }
        compose.onNodeWithText("En mayo").performClick()
        capture("73-cierre-respuesta")
        compose.onNodeWithText("«Der Bundestag stimmt im März darüber ab.»").assertExists()
        // TalkBack: cuál es la correcta y cuál elegiste
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Respuesta correcta")).assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Tu elección")).assertExists()
        // La respuesta no se cambia una vez dada
        compose.onNodeWithText("En marzo").performClick()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Tu elección")).assertExists()
    }

    // ---------- Reproductor (1b) ----------

    @Test
    fun reproductor_bucleSinVozYSubtitulos_enSuMenu() {
        val toggled = mutableListOf<String>()
        setContent {
            BimodalMiniPlayerStrip(
                playback = PlaybackUiState(isPlaying = true, totalItems = 12, karaokeMode = KaraokeMode.LOOP),
                onTogglePlayPause = {},
                onPrev = {},
                onNext = {},
                onClose = {},
                learningTools = true,
                karaokeMode = KaraokeMode.LOOP,
                onToggleLoop = { toggled += "bucle" },
                onToggleSilent = { toggled += "sinvoz" },
                onToggleSubtitles = { toggled += "subtitulos" }
            )
        }
        compose.onNodeWithContentDescription("Opciones de escucha").performClick()
        listOf("Repetir la frase", "Sin voz (lees tú)", "Subtítulos traducidos").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Subtítulos traducidos").performClick()
        assertEquals(listOf("subtitulos"), toggled)
    }

    @Test
    fun reproductor_sinModoAprender_noTieneMenuDeEscucha() {
        setContent {
            BimodalMiniPlayerStrip(
                playback = PlaybackUiState(isPlaying = true, totalItems = 12),
                onTogglePlayPause = {},
                onPrev = {},
                onNext = {},
                onClose = {}
            )
        }
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Opciones de escucha")))
            .assertCountEquals(0)
    }

    // ---------- Montaje ----------

    private fun showHub(
        onQuickAction: (ActionKind) -> Unit = {},
        onAnalyzeContrast: () -> Unit = {},
        onCheckFactCheckers: () -> Unit = {}
    ) = setContent {
        FloatingAiActionHub(
            aiState = ArticleAiState(),
            isWorking = false,
            cancelledText = "Cancelado",
            expanded = true,
            onToggleExpanded = {},
            onDismiss = {},
            onSummarize = {},
            onQuickAction = onQuickAction,
            onAnalyzeContrast = onAnalyzeContrast,
            onCheckFactCheckers = onCheckFactCheckers,
            onStopAi = {}
        )
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent { PulsoTheme(themeMode = ThemeMode.LIGHT) { content() } }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        val node = if (roots.fetchSemanticsNodes().size == 1) compose.onRoot() else roots[0]
        val bitmap = runCatching { node.captureToImage().asAndroidBitmap() }.getOrNull() ?: return
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(dir, "$name.png").length() > 0)
    }
}
