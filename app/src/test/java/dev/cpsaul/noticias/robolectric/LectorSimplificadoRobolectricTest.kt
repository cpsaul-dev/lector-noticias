package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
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
 * Lector más simple (1.7.0): el menú de IA (Resumen, Traducir, Verificar y, con el modo aprender, Aprender), el cierre de la lectura sin rojo y las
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
    fun menuIa_sinModoAprender_tresAcciones() {
        showHub()
        capture("70-menu-ia")
        listOf("Resumen", "Traducir", "Verificar").forEach { compose.onNodeWithText(it).assertExists() }
        // Sin el modo aprender idiomas no sale «Aprender»; ni etiquetas largas ni «omite» (G13)
        listOf("Aprender", "Contexto", "Contraste", "Fuentes y qué omite", "Matriz de cobertura", "Resumen ejecutivo")
            .forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun menuIa_conModoAprender_cuatroAcciones_yAprenderAbreLaHoja() {
        var opened = 0
        showHub(onOpenLearning = { opened++ })
        capture("70b-menu-ia-aprender")
        listOf("Resumen", "Traducir", "Verificar", "Aprender").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Aprender").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun menuIa_etiquetasEnUnaLinea_textoIzquierdaIconoDerecha() {
        // Móvil estrecho y letra grande (130 %): ninguna etiqueta se parte ni se corta
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                Box(Modifier.width(300.dp)) {
                    hub(onOpenLearning = {})
                }
            }
        }
        for (label in listOf("Resumen", "Traducir", "Verificar", "Aprender")) {
            val textNode = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.first()
            assertEquals("«$label» debe ir en una línea", 1, layout.lineCount)
            assertFalse("«$label» no debe cortarse", layout.isLineEllipsized(0))
            // Sin salto de línea, didOverflowWidth da falsos positivos por redondeo: se mira que el texto
            // entero quepa en su pastilla
            assertTrue("«$label» se mide entero", textNodeWidth(textNode) + 0.5f >= layout.size.width)
            // La pastilla (nodo con clic) contiene el texto; el texto va en su mitad izquierda
            val pill = compose.onNode(hasClickAction() and hasText(label)).fetchSemanticsNode().boundsInRoot
            val text = textNode.boundsInRoot
            assertTrue("«$label» cabe en su pastilla", text.right <= pill.right + 0.5f)
            assertTrue("El texto de «$label» va a la izquierda del icono", text.center.x < pill.center.x)
        }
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
        listOf("Atrás", "Contexto", "Puntos discutibles", "Contraste de fuentes", "Verificadores")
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
        compose.onNodeWithText("Repasa las 3 palabras de este texto").performClick()
        assertEquals(1, review)
    }

    @Test
    fun cierre_anadirPalabras_pideYLuegoDiceCuantas() {
        var asked = 0
        var added by mutableStateOf<Int?>(null)
        setContent {
            ComprehensionSectionCard(
                questions = emptyList(),
                isLoading = false,
                onGenerate = {},
                onAddWords = { asked++ },
                addedWordsCount = added
            )
        }
        capture("74-cierre-anadir-palabras")
        compose.onNodeWithText("Añadir 5 palabras al repaso").performClick()
        assertEquals(1, asked)
        added = 4
        compose.waitForIdle()
        compose.onNodeWithText("Añadidas 4 palabras a tu repaso").assertExists()
        compose.onAllNodesWithText("Añadir 5 palabras al repaso").assertCountEquals(0)
        added = 0
        compose.waitForIdle()
        compose.onNodeWithText("Ya tienes las palabras útiles de este texto").assertExists()
    }

    @Test
    fun cierre_anadiendo_soloElGiro_yEtiquetaEnUnaLinea() {
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                Box(Modifier.width(360.dp)) {
                    ComprehensionSectionCard(
                        questions = emptyList(),
                        isLoading = false,
                        onGenerate = {},
                        onAddWords = {},
                        isAddingWords = true
                    )
                }
            }
        }
        val node = compose.onNodeWithText("Añadir 5 palabras al repaso", useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals(1, results.first().lineCount)
        assertFalse(results.first().isLineEllipsized(0))
        // Mientras la IA trabaja no se puede volver a pedir
        compose.onNodeWithTag("add_article_words").assertIsNotEnabled()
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
    fun reproductor_bucleSinVozYSubtitulos_enElMenuDeVelocidad() {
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
        compose.onNodeWithContentDescription("Velocidad 1× y opciones de escucha").performClick()
        listOf("Repetir la frase", "Sin voz (lees tú)", "Subtítulos traducidos").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Subtítulos traducidos").performClick()
        assertEquals(listOf("subtitulos"), toggled)
    }

    @Test
    fun reproductor_diceLaFraseYLaVelocidadSeEligeEnUnMenu() {
        val speeds = mutableListOf<Float>()
        setContent {
            BimodalMiniPlayerStrip(
                playback = PlaybackUiState(isPlaying = true, totalItems = 12, currentIndex = 2),
                onTogglePlayPause = {},
                onPrev = {},
                onNext = {},
                onClose = {},
                onSetSpeed = { speeds += it }
            )
        }
        // Antes se veía un «1» suelto (la posición recortada); ahora la posición se lee entera.
        compose.onNodeWithText("Frase 3 de 12").assertIsDisplayed()
        capture("80-reproductor-barra")
        compose.onNodeWithContentDescription("Velocidad 1×. Toca para cambiarla").performClick()
        capture("81-reproductor-velocidad")
        // Sin modo aprender, el menú solo tiene velocidades.
        compose.onAllNodesWithText("Repetir la frase").assertCountEquals(0)
        compose.onNodeWithText("1.25×").performClick()
        assertEquals(listOf(1.25f), speeds)
    }

    // ---------- Montaje ----------

    private fun textNodeWidth(node: androidx.compose.ui.semantics.SemanticsNode): Float = node.boundsInRoot.width

    private fun showHub(
        onQuickAction: (ActionKind) -> Unit = {},
        onAnalyzeContrast: () -> Unit = {},
        onCheckFactCheckers: () -> Unit = {},
        onOpenLearning: (() -> Unit)? = null
    ) = setContent { hub(onQuickAction, onAnalyzeContrast, onCheckFactCheckers, onOpenLearning) }

    @Composable
    private fun hub(
        onQuickAction: (ActionKind) -> Unit = {},
        onAnalyzeContrast: () -> Unit = {},
        onCheckFactCheckers: () -> Unit = {},
        onOpenLearning: (() -> Unit)? = null
    ) {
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
            onStopAi = {},
            onOpenLearning = onOpenLearning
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
