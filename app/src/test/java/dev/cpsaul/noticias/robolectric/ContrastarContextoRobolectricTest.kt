package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.RelatedNews
import dev.cpsaul.noticias.ai.RelatedNewsBuilder
import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.ai.SourceContrastBuilder
import dev.cpsaul.noticias.ai.SourceText
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.ui.components.RelatedNewsCard
import dev.cpsaul.noticias.ui.components.SourceContrastCard
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.screens.READER_MORE_TAG
import dev.cpsaul.noticias.ui.screens.READER_TEXT_REPORT_TAG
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
import java.time.Instant

/**
 * «Contrastar» y «Contexto» en pantalla (2.10.0): lo que escribe la IA lleva su rótulo y lo del medio, su cita y
 * su enlace. Medios y noticias son de mentira.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h1500dp-xxhdpi")
class ContrastarContextoRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<String>()

    private fun article(id: String, day: String, title: String, body: String) = ArticleEntity(
        id = id, feedId = "f", title = title, contentMarkdown = body, url = "https://ejemplo.org/$id",
        publishedAt = Instant.parse("${day}T10:00:00Z").toEpochMilli()
    )

    private val current = article("abierto", "2026-12-22", "El Congreso aprueba la ley de vivienda", "El Congreso aprobó este martes la ley de vivienda.")

    private val sources = listOf(
        current to "Diario Uno",
        article("web:ES:es:valle", "2026-12-22", "Los propietarios irán al Constitucional", "La patronal recurrirá la ley.") to "El Valle",
        article("norte", "2026-12-22", "Los inquilinos piden más", "El tope llega tarde.") to "Norte Noticias",
        article("oct", "2026-10-02", "El Gobierno presenta su ley de vivienda", "El Gobierno presentó la ley.") to "El Valle",
        article("nov", "2026-11-11", "Los caseros rechazan la ley", "Pidieron retirarla.") to "Norte Noticias",
        article("dic", "2026-12-10", "La ley de vivienda pasa la comisión por un voto", "") to "La Gaceta",
        article("europa", "2026-12-15", "Así funciona el tope del alquiler en otros países", "Varias ciudades limitan ya las subidas.") to "El Valle"
    ).mapIndexed { i, (article, outlet) -> SourceText.of(i + 1, article, outlet) } + SourceText.of(
        8, ClaimReviewEntry("v", "No, la ley de vivienda no permite ocupar pisos vacíos", "Falso", "Verificador Ejemplo", "https://verificador.example/ley", publishedDate = "2026-12-18")
    )

    private fun contrast(factChecks: Boolean = true) = SourceContrastBuilder.parse(
        """{"articulo": "La ley protege a los inquilinos.", "visiones": [
            {"idea": "El tope ya vació el mercado una vez", "quien": "Propietarios", "texto": "El límite hará que se retiren pisos.", "cambia": "La ley puede dañar a quien alquila.", "citas": [{"fuente": 2, "cita": "La patronal recurrirá la ley"}]},
            {"idea": "Sin vivienda pública no basta", "quien": "Asociación de inquilinos", "texto": "La ley se queda corta.", "cambia": "El tope solo no arregla el problema.", "citas": [{"fuente": 3, "cita": ""}]}
        ], "verificadores": ${if (factChecks) """[{"fuente": 8, "texto": "Circula que la ley permite ocupar pisos; es falso.", "cita": ""}]""" else "[]"}}""", sources
    )!!.copy(origin = ExecutionTarget.CHATGPT_OAUTH)

    private fun related(steps: Int = 3): RelatedNews {
        val timeline = listOf(4 to "Propuso limitar el alquiler en las ciudades más caras.", 5 to "Los propietarios pidieron retirarla.", 6 to "Salió adelante con la mayoría mínima.")
        fun json(items: List<Pair<Int, String>>) = items.joinToString(",", "[", "]") { (n, text) -> """{"fuente": $n, "texto": "$text"}""" }
        return RelatedNewsBuilder.parse(
            """{"antecedentes": ${json(timeline.take(steps))}, "relacionadas": ${json(listOf(7 to "En otras ciudades el tope no ha dado siempre el mismo resultado."))}}""", sources
        )!!.copy(origin = ExecutionTarget.CHATGPT_OAUTH)
    }

    private fun showContrast(value: SourceContrast, theme: ThemeMode = ThemeMode.LIGHT) = card(theme) {
        SourceContrastCard(value, originLabel = "ChatGPT", onOpenArticle = { opened += it.id }, onOpenUrl = { opened += it })
    }

    private fun showRelated(value: RelatedNews, theme: ThemeMode = ThemeMode.LIGHT) = card(theme) {
        RelatedNewsCard(value, originLabel = "ChatGPT", onOpenArticle = { opened += it.id }, onOpenUrl = { opened += it })
    }

    private fun card(theme: ThemeMode, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            PulsoTheme(themeMode = theme) {
                Surface { Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) { content() } }
            }
        }
        compose.waitForIdle()
    }

    /** Cada punto separa lo que escribe la IA de la cita del medio, y la cita lleva al medio. */
    @Test
    fun contrastar_separaLoDeLaIaDeLaCitaYAbreElMedio() {
        showContrast(contrast())
        capture("90-contrastar")
        compose.onAllNodesWithText("Escrito por la IA").assertCountEquals(3)
        val tops = listOf("El tope ya vació el mercado una vez", "Propietarios: El límite hará que se retiren pisos.", "Qué cambia en esta noticia: La ley puede dañar a quien alquila.", "«La patronal recurrirá la ley»", "Sin vivienda pública no basta", "Verificadores")
            .map { compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("«La patronal recurrirá la ley»", useUnmergedTree = true).performScrollTo().performClick()
        // Sin cita queda el titular del medio, tal cual.
        compose.onNodeWithText("«Los inquilinos piden más»", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Verificador Ejemplo: Falso", useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("https://ejemplo.org/web:ES:es:valle", "norte", "https://verificador.example/ley"), opened)
        compose.onNodeWithText("la app no las comprueba", substring = true).assertExists()
    }

    @Test
    fun contrastar_oscuroYSinVerificadores() {
        showContrast(contrast(factChecks = false), ThemeMode.DARK)
        capture("90b-contrastar-oscuro")
        compose.onNodeWithText("No quiere decir que esté comprobado", substring = true).assertExists()
    }

    @Test
    fun contrastar_sinNadaQueAporteLoDice() {
        showContrast(SourceContrast(views = emptyList(), outletsRead = 8, origin = ExecutionTarget.CHATGPT_OAUTH))
        capture("90c-contrastar-sin-nada")
        compose.onNodeWithText("No encontré otros puntos de vista que aporten algo: la IA leyó textos de 8 medios", substring = true).assertExists()
        compose.onAllNodesWithText("Escrito por la IA").assertCountEquals(0)
    }

    @Test
    fun contexto_lineaTemporalArribaYRelacionadasDebajo() {
        showRelated(related())
        capture("91-contexto")
        val tops = listOf("Cómo se llegó hasta aquí", "El Gobierno presenta su ley de vivienda", "Los caseros rechazan la ley", "La ley de vivienda pasa la comisión por un voto", "Noticias relacionadas", "Así funciona el tope del alquiler en otros países")
            .map { compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        compose.onAllNodesWithText("Escrito por la IA", useUnmergedTree = true).assertCountEquals(4)
        compose.onNodeWithText("Los caseros rechazan la ley", useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("nov"), opened)
    }

    @Test
    fun contexto_sinSucesosSuficientesSoloLasRelacionadas() {
        showRelated(related(steps = 2), ThemeMode.DARK)
        capture("91b-contexto-oscuro")
        compose.onAllNodesWithText("Cómo se llegó hasta aquí").assertCountEquals(0)
        compose.onNodeWithText("Los caseros rechazan la ley", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
    fun lector_ensenaLasTarjetasYComoEstaHechoEstaEnMas() {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = current, sourceName = "Diario Uno", timelineArticles = emptyList(),
                    aiState = ArticleAiState(related = related()), factCheckState = ArticleFactCheckState(),
                    cloudAllowed = false, showBackButton = true, onBack = {}, onToggleBookmark = {}, onSummarize = {}, onQuickAction = {},
                    onAnalyzeContrast = {}, onStopAi = {}, onVerifyClaims = {}, onOpenUrl = {}, onShareArticle = {}, onSelectRelatedArticle = {},
                    learningPrefs = LearningPreferences(enabled = false)
                )
            }
        }
        compose.waitForIdle()
        capture("92-lector-contexto")
        compose.onNodeWithText("Contexto").assertExists()
        compose.onNodeWithTag(READER_MORE_TAG).performClick()
        compose.onNodeWithTag(READER_TEXT_REPORT_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cómo está hecho este texto", substring = true).assertExists()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
