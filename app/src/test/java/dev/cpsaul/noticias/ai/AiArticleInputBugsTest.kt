package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ArticleSearch
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fallos encontrados en la revisión del 2026-12-05, cada uno con su caso. */
class AiArticleInputBugsTest {

    private val templates = JSONObject(File("src/main/assets/ai-templates/templates_empty.json").readText())
        .getJSONObject("templates")
    private val nonce = Regex("""<<<DATO-([a-z0-9]+)>>>""")

    private fun fill(template: String, values: Map<String, String>): String =
        values.entries.fold(template) { acc, (k, v) -> acc.replace("\${$k}", v) }

    /** La plantilla `user` del lector, rellenada, debe ser exactamente lo que se envía (titular incluido). */
    @Test
    fun readerUserTemplatesMatchWhatIsSent() {
        val title = "Regierung beschließt Klimagesetz"
        val body = "Die Bundesregierung hat am Montag ein Klimagesetz beschlossen.\n\nDer Bundestag stimmt im März ab."
        // 1.8.1: la línea de la app (medio, fecha, tipo, si está completo) va delante del texto delimitado.
        val meta = ArticleMeta(outlet = "derstandard.at", publishedDate = "2026-12-08", kind = PieceKind.NEWS, truncated = false)
        val info = "article_info" to meta.promptLine()
        val cases = listOf(
            AITaskType.Summarize("a", body, title = title, meta = meta) to mapOf("article_title" to title, "article_markdown" to body, info),
            AITaskType.QuickAction(ActionKind.SOURCE_AUDIT, body, "es", title = title, meta = meta) to mapOf("article_title" to title, "text_segment" to body, info),
            AITaskType.QuickAction(ActionKind.BACKGROUND_CONTEXT, body, "es", title = title, meta = meta) to mapOf("article_title" to title, "text_segment" to body, info),
            AITaskType.QuickAction(ActionKind.TRANSLATE, body, "es") to mapOf("text_segment" to body)
        )
        cases.forEach { (task, values) ->
            val spec = AiPromptBuilder.build(task)
            val n = nonce.find(spec.userPrompt)!!.groupValues[1]
            val expected = fill(templates.getJSONObject(spec.taskId).getString("user"), values + ("nonce" to n))
            assertEquals("${spec.taskId}: plantilla user", expected, spec.userPrompt)
        }
    }

    @Test
    fun summaryWithoutTitleStillSendsTheBody() {
        val spec = AiPromptBuilder.build(AITaskType.Summarize("a", "Solo cuerpo."))
        assertTrue(spec.userPrompt.contains("Solo cuerpo."))
        assertFalse(spec.userPrompt.contains("Title:"))
    }

    @Test
    fun redactorKeepsLargeFiguresButStillHidesPhones() {
        val text = "El plan cuesta 1.250.000.000 euros, la deuda llega a 1 600 000 000 € y el fondo a $ 2 500 000 000. " +
            "Afecta a 250.000.000 de personas. Información: +34 612 345 678 o 912345678."
        val out = PayloadRedactor.redact(text)
        listOf("1.250.000.000 euros", "1 600 000 000 €", "2 500 000 000", "250.000.000 de personas")
            .forEach { assertTrue("se borró la cifra «$it»: $out", out.contains(it)) }
        assertFalse(out.contains("612 345 678"))
        assertFalse(out.contains("912345678"))
    }

    @Test
    fun timeoutFollowsEachDeclaredTask() {
        assertEquals(60_000L, NewsAiRules.maxWaitMillis(NewsAiRules.TASK_STORY_SUMMARY))
        assertEquals(60_000L, NewsAiRules.maxWaitMillis(NewsAiRules.TASK_CONTRAST))
        assertEquals(25_000L, NewsAiRules.maxWaitMillis(NewsAiRules.TASK_QUICK_TRANSLATE))
        assertEquals(NewsAiRules.DEFAULT_MAX_WAIT_MILLIS, NewsAiRules.maxWaitMillis("tarea_desconocida"))
        // 1.12.7: la regla declarada a AiHub sigue en 25 s, pero la app espera también la generación
        // de un bloque largo (antes cortaba la traducción del cuerpo a los 25 s).
        assertEquals(90_000L, NewsAiRules.callTimeoutMillis(NewsAiRules.TASK_QUICK_TRANSLATE))
        assertEquals(45_000L, NewsAiRules.callTimeoutMillis(NewsAiRules.TASK_SUMMARIZE))
    }

    private fun article(title: String, body: String = "Texto.", summary: String? = null) = ArticleEntity(
        id = title, feedId = "f", title = title, contentMarkdown = body, summary = summary, url = "u", publishedAt = 0L
    )

    @Test
    fun searchFoldsCaseAccentsAndSharpS() {
        assertEquals("osterreich strasse energia", ArticleSearch.fold("Österreich Straße Energía"))
        val ids = emptySet<String>()
        assertTrue(ArticleSearch.matches(article("Österreich wählt"), "österreich", ids))
        assertTrue(ArticleSearch.matches(article("La energía solar"), "ENERGIA", ids))
        assertTrue(ArticleSearch.matches(article("x", summary = "Resumen sobre Múnich"), "munich", ids))
        assertFalse(ArticleSearch.matches(article("Otra cosa"), "munich", ids))
        assertTrue(ArticleSearch.matches(article("Otra cosa"), "munich", setOf("Otra cosa")))
    }

    @Test
    fun ftsQueryUsesPrefixesAndIgnoresSymbols() {
        assertEquals("klima* gesetz*", ArticleSearch.ftsQuery("  klima, gesetz! "))
        assertNull(ArticleSearch.ftsQuery(" ¿? "))
    }

    @Test
    fun storedSummaryFollowsThePhoneLanguage() {
        val es = article("t", summary = "- El Gobierno aprobó la ley.").copy(summaryOrigin = StoredSummary.encodeOrigin(ExecutionTarget.CHATGPT_OAUTH, "es"))
        assertEquals("CHATGPT_OAUTH|es", es.summaryOrigin)
        assertEquals(ExecutionTarget.CHATGPT_OAUTH, StoredSummary.originTarget(es.summaryOrigin))
        assertTrue(StoredSummary.isCurrent(es, "es"))
        assertTrue(StoredSummary.isStale(es, "de"))
        // Resúmenes antiguos, sin idioma guardado: se juzga por el texto.
        val legacyDe = article("t", summary = "- Die Regierung hat das Gesetz mit der Mehrheit beschlossen und die Opposition ist dagegen.")
            .copy(summaryOrigin = "LOCAL_ONNX_GEMMA")
        assertEquals(ExecutionTarget.LOCAL_ONNX_GEMMA, StoredSummary.originTarget(legacyDe.summaryOrigin))
        assertTrue(StoredSummary.isStale(legacyDe, "es"))
        assertTrue(StoredSummary.isCurrent(legacyDe, "de"))
        assertFalse(StoredSummary.isStale(article("sin resumen"), "es"))
    }

    @Test
    fun translatedTitleIsOneCleanLine() {
        assertEquals("Austria sube las pensiones", ArticleTranslationBlocks.cleanTitle("# Austria sube las pensiones\n"))
        assertEquals("Austria sube las pensiones", ArticleTranslationBlocks.cleanTitle("\"Austria sube las pensiones\""))
        assertEquals("Austria sube las pensiones", ArticleTranslationBlocks.cleanTitle("```\nAustria sube las pensiones\n```"))
    }
}
