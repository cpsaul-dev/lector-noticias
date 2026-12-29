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
import dev.cpsaul.noticias.ai.ContrastCandidate
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.ai.SourceContrastBuilder
import dev.cpsaul.noticias.ai.TopicTimeline
import dev.cpsaul.noticias.ai.TopicTimelineBuilder
import dev.cpsaul.noticias.data.factcheck.FactCheckMatch
import dev.cpsaul.noticias.data.factcheck.FactCheckRecheck
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.ui.components.SourceContrastCard
import dev.cpsaul.noticias.ui.components.TopicTimelineCard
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
 * «Contrastar» y «Contexto» en pantalla (2.9.0). Las respuestas de la IA pasan por los comprobadores de
 * verdad: lo que se ve en las capturas es lo que dejarían pasar. Medios y noticias son de mentira.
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

    private val current = article(
        "abierto", "2026-12-22", "El Congreso aprueba la ley de vivienda",
        "El Congreso aprobó este martes la ley de vivienda, que limita el precio del alquiler en las zonas tensionadas.\n\n" +
            "El Gobierno calcula que la norma beneficiará a 2 millones de inquilinos."
    )
    private val valle = article(
        "web:ES:es:valle", "2026-12-22", "La ley de vivienda sale adelante",
        "El Congreso aprobó la ley de vivienda, que limita el precio del alquiler en las zonas tensionadas, por 176 votos a favor.\n\n" +
            "La patronal inmobiliaria anunció que recurrirá la ley ante el Tribunal Constitucional."
    )
    private val norte = article(
        "norte", "2026-12-22", "Vivienda: luz verde a la ley",
        "La norma beneficiará a 1,4 millones de inquilinos, según los cálculos del Banco de España sobre la ley de vivienda."
    )

    private fun contrast(): SourceContrast {
        val candidates = listOf(
            ContrastCandidate(1, "Diario Uno", current), ContrastCandidate(2, "El Valle", valle), ContrastCandidate(3, "Norte Noticias", norte)
        )
        val answer = """{"puntos": [
            {"tipo": "coincide", "texto": "El Congreso aprobó la ley de vivienda, que limita el precio del alquiler en las zonas tensionadas.", "citas": [
                {"fuente": 1, "cita": "aprobó este martes la ley de vivienda, que limita el precio del alquiler"},
                {"fuente": 2, "cita": "aprobó la ley de vivienda, que limita el precio del alquiler en las zonas tensionadas"}]},
            {"tipo": "difiere", "texto": "Cuántos inquilinos se beneficiarán de la norma.", "citas": [
                {"fuente": 1, "cita": "la norma beneficiará a 2 millones de inquilinos"},
                {"fuente": 3, "cita": "La norma beneficiará a 1,4 millones de inquilinos, según los cálculos del Banco de España"}]},
            {"tipo": "anade", "texto": "La patronal inmobiliaria recurrirá la ley ante el Tribunal Constitucional.", "citas": [
                {"fuente": 2, "cita": "anunció que recurrirá la ley ante el Tribunal Constitucional"}]},
            {"tipo": "anade", "texto": "La ley subirá los alquileres un 20 %.", "citas": [{"fuente": 2, "cita": "limita el precio del alquiler en las zonas tensionadas"}]}
        ]}"""
        val checked = SourceContrastBuilder.parse(answer, candidates, "es", firstNumber = 2)!!
        return verifiersOnly().copy(
            claims = checked.claims, citations = checked.citations, dropped = checked.dropped, webCount = 1,
            webCountries = listOf("ES"), homeCountry = "ES", origin = ExecutionTarget.CHATGPT_OAUTH
        )
    }

    private fun verifiersOnly() = SourceContrast(
        verifiers = FactCheckRecheck(
            matches = listOf(
                FactCheckMatch(
                    ClaimReviewEntry(
                        id = "v", claimText = "La ley de vivienda permite ocupar pisos vacíos", ratingLabel = "Falso", publisherName = "Verificador Ejemplo",
                        reviewUrl = "https://verificador.example/ley", publishedDate = "2026-12-18"
                    ),
                    articleSentence = "El Congreso aprobó este martes la ley de vivienda"
                )
            ),
            consulted = listOf("Maldita.es", "Newtral", "Verificador Ejemplo"), checkedAtMillis = 1_798_000_000_000L, feedsReached = true
        )
    )

    private fun timeline(): TopicTimeline {
        val entries = TopicTimelineBuilder.select(
            current,
            listOf(
                article("oct", "2026-10-02", "El Gobierno presenta su ley de vivienda", "El Gobierno presentó este viernes la ley de vivienda, que limitará el alquiler en las ciudades con precios altos."),
                article("nov", "2026-11-11", "Los caseros rechazan la ley", "Las asociaciones de propietarios rechazaron la ley de vivienda y pidieron retirarla."),
                article("dic", "2026-12-10", "La ley de vivienda llega al Congreso con dudas", "La comisión de Vivienda votó el texto."),
                article("otro", "2026-09-01", "La vivienda de un actor sale a la venta", "Un actor vende su casa de la costa.")
            ),
            { mapOf("oct" to "El Valle", "nov" to "Norte Noticias", "dic" to "La Gaceta", "abierto" to "Diario Uno")[it.id] ?: it.id }
        )
        val answer = """{"hitos": [
            {"noticia": 1, "mismo_tema": false, "texto": "", "cita": ""},
            {"noticia": 2, "mismo_tema": true, "texto": "El Gobierno presentó la ley de vivienda, que limitará el alquiler en las ciudades con precios altos.", "cita": "El Gobierno presentó este viernes la ley de vivienda, que limitará el alquiler"},
            {"noticia": 3, "mismo_tema": true, "texto": "Las asociaciones de propietarios rechazaron la ley.", "cita": "Las asociaciones de propietarios rechazaron la ley de vivienda y pidieron retirarla"},
            {"noticia": 4, "mismo_tema": true, "texto": "La comisión aprobó el texto por 20 votos.", "cita": "La comisión de Vivienda votó el texto"},
            {"noticia": 5, "mismo_tema": true, "texto": "El Congreso aprobó la ley de vivienda.", "cita": "El Congreso aprobó este martes la ley de vivienda"}
        ]}"""
        return TopicTimelineBuilder.parse(answer, entries, "es")!!.copy(origin = ExecutionTarget.CHATGPT_OAUTH)
    }

    private fun showContrast(value: SourceContrast, theme: ThemeMode = ThemeMode.LIGHT) = card(theme) {
        SourceContrastCard(value, current, originLabel = "ChatGPT".takeIf { value.origin != null }, onOpenArticle = { opened += it.id }, onOpenUrl = { opened += it })
    }

    private fun card(theme: ThemeMode, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            PulsoTheme(themeMode = theme) {
                Surface { Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) { content() } }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun contrastar_verificadoresPrimeroYCitasNumeradasQueSeAbren() {
        showContrast(contrast())
        capture("90-contrastar")
        val verifiers = compose.onNodeWithText("Verificadores").fetchSemanticsNode().boundsInRoot.top
        val shared = compose.onNodeWithText("En qué coinciden").fetchSemanticsNode().boundsInRoot.top
        val quotes = compose.onNodeWithText("Citas").fetchSemanticsNode().boundsInRoot.top
        assertTrue(verifiers < shared && shared < quotes)
        // La cita [1] es la del verificador; las de los medios siguen desde [2].
        compose.onNodeWithText("Cuántos inquilinos se beneficiarán de la norma. [4] [5]").assertExists()
        compose.onAllNodesWithText("20 %", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Se ha quitado 1 frase que no se pudo comprobar.").assertExists()
        compose.onNodeWithText("Verificador Ejemplo: Falso", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("«La norma beneficiará a 1,4 millones de inquilinos, según los cálculos del Banco de España»", useUnmergedTree = true)
            .performScrollTo().performClick()
        compose.onNodeWithText("«anunció que recurrirá la ley ante el Tribunal Constitucional»", useUnmergedTree = true).performScrollTo().performClick()
        // La cita del artículo abierto no lleva a ningún sitio.
        compose.onNodeWithText("«la norma beneficiará a 2 millones de inquilinos»", useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("https://verificador.example/ley", "norte", "https://ejemplo.org/web:ES:es:valle"), opened)
    }

    @Test
    fun contrastar_oscuro() {
        showContrast(contrast(), ThemeMode.DARK)
        capture("90b-contrastar-oscuro")
    }

    @Test
    fun contrastar_sinIaQuedanLosVerificadores() {
        showContrast(verifiersOnly())
        compose.onNodeWithText("Verificadores").assertExists()
        compose.onAllNodesWithText("Citas").assertCountEquals(0)
        compose.onAllNodesWithText("Google News", substring = true).assertCountEquals(0)
    }

    @Test
    fun contexto_lineaTemporalConFechasMediosYCitas() {
        card(ThemeMode.LIGHT) { TopicTimelineCard(timeline(), onOpenArticle = { opened += it.id }, onOpenUrl = { opened += it }, originLabel = "ChatGPT") }
        capture("91-contexto")
        val tops = listOf("presentó la ley de vivienda, que limitará el alquiler en las ciudades con precios altos. [1]", "rechazaron la ley. [2]", "llega al Congreso con dudas [3]", "El Congreso aprobó la ley de vivienda. [4]")
            .map { compose.onNodeWithText(it, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        // Fuera la noticia de otro tema; la frase con un dato inventado se cambia por el titular y se dice.
        compose.onAllNodesWithText("actor", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("20 votos", substring = true).assertCountEquals(0)
        compose.onNodeWithText("En 1 noticia sale el titular del medio: la frase de la IA no se pudo comprobar.").assertExists()
        compose.onNodeWithText("[2] Norte Noticias", useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("nov"), opened)
    }

    @Test
    fun contexto_oscuro() {
        card(ThemeMode.DARK) { TopicTimelineCard(timeline(), onOpenArticle = {}, onOpenUrl = {}, originLabel = "ChatGPT") }
        capture("91b-contexto-oscuro")
    }

    @Test
    @Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
    fun lector_ensenaLasTarjetasYComoEstaHechoEstaEnMas() {
        compose.setContent {
            PulsoTheme {
                ArticleDetailScreen(
                    article = current, sourceName = "Diario Uno", timelineArticles = emptyList(),
                    aiState = ArticleAiState(timeline = timeline()), factCheckState = ArticleFactCheckState(),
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
