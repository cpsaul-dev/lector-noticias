package dev.cpsaul.noticias.ai

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 en los prompts (guía de verificación, V9.2, V9.10): todas las tareas que escriben sobre una
 * noticia llevan la regla de no inventar, ninguna pide la orientación de un medio y Contexto
 * rápido solo usa el propio texto.
 */
class P0PromptsTest {

    private val sources = listOf(StorySourceItem("A", "t", "l"), StorySourceItem("B", "t", "l"))
    private val newsTasks = listOf(
        AITaskType.Summarize("a", "x", outputLanguageCode = "es"),
        AITaskType.QuickAction(ActionKind.SOURCE_AUDIT, "x", "es"),
        AITaskType.QuickAction(ActionKind.BACKGROUND_CONTEXT, "x", "es"),
        AITaskType.ContrastSources("c", sources, "es"),
        AITaskType.SummarizeStory("s", sources, "es")
    )

    @Test
    fun everyNewsTaskCarriesTheGroundingRule() {
        newsTasks.forEach { task ->
            val prompt = AiPromptBuilder.build(task).systemPrompt
            assertTrue("${task::class.simpleName}: falta la regla P0", prompt.contains(AiPromptBuilder.GROUNDING_GUARD))
        }
        val translate = AiPromptBuilder.build(AITaskType.QuickAction(ActionKind.TRANSLATE, "x", "es")).systemPrompt
        assertTrue(translate.contains("Do not add, drop or change any number, date or name."))
    }

    /** V9.2: ningún prompt pide sesgo, orientación ni línea editorial; solo lo prohíben. */
    @Test
    fun noPromptAsksForPoliticalOrientation() {
        val forbidden = Regex("""(?i)\b(bias|biased|orientation|leaning|left-wing|right-wing|ideolog\w*|editorial line|sesgo|orientaci[oó]n|izquierda|derecha)\b""")
        (newsTasks + AITaskType.QuickAction(ActionKind.TRANSLATE, "x", "es")).forEach { task ->
            val prompt = AiPromptBuilder.build(task).systemPrompt
                .replace(AiPromptBuilder.GROUNDING_GUARD, "")
                .replace("Do not label outlets politically", "")
            assertFalse("${task::class.simpleName} habla de orientación: $prompt", forbidden.containsMatchIn(prompt))
        }
    }

    @Test
    fun quickContextUsesOnlyTheTextAndAsksForQuotes() {
        val spec = AiPromptBuilder.build(AITaskType.QuickAction(ActionKind.BACKGROUND_CONTEXT, "x", "es"))
        assertTrue(spec.expectJson)
        assertTrue(spec.systemPrompt.contains("Using only this text"))
        assertTrue(spec.systemPrompt.contains(AiPromptBuilder.CONTEXT_JSON_SHAPE))
        assertFalse(spec.systemPrompt.contains("essential background"))
    }

    private val article = "Title: Debate en el Parlamento\n\nEl Parlamento debatió ayer la reforma fiscal que el Gobierno presentó en marzo. " +
        "La oposición pide retirar el artículo que sube el IVA de los alimentos al 10 %."

    @Test
    fun quickContextKeepsOnlyQuotedAndGroundedPoints() {
        val raw = """{"puntos": [
            {"texto": "El Gobierno presentó la reforma en marzo.", "cita": "la reforma fiscal que el Gobierno presentó en marzo"},
            {"texto": "La reforma se aprobó en 2019 con el apoyo del ministro Pérez.", "cita": "la reforma fiscal que el Gobierno presentó en marzo"},
            {"texto": "La oposición quiere retirar la subida del IVA.", "cita": "una cita que no está en el texto de ninguna manera posible"}
        ]}"""
        val context = QuickContextBuilder.parse(raw, article, "es", "es")
        assertNotNull(context)
        assertEquals(1, context!!.points.size)
        assertEquals(2, context.dropped)
        assertTrue(QuickContextBuilder.format(context).contains("«la reforma fiscal que el Gobierno presentó en marzo»"))
    }

    /** V9.10: «la reforma de 2023» sin explicar no se puede rellenar con lo que la IA recuerda. */
    @Test
    fun quickContextCannotFillInFromMemory() {
        val text = "Title: Vuelve el debate\n\nLos sindicatos critican que la reforma de 2023 no se haya aplicado todavía en todas las regiones."
        val raw = """{"puntos": [{"texto": "La reforma de 2023 subió el salario mínimo a 1.134 euros.", "cita": "critican que la reforma de 2023 no se haya aplicado todavía"}]}"""
        val context = QuickContextBuilder.parse(raw, text, "es", "es")!!
        assertTrue(context.points.isEmpty())
        assertEquals(1, context.dropped)
    }

    @Test
    fun quickContextEmptyAndInvalidAnswers() {
        assertEquals(0, QuickContextBuilder.parse("""{"puntos": []}""", article, "es", "es")!!.points.size)
        assertNull(QuickContextBuilder.parse("Antecedentes: la reforma…", article, "es", "es"))
    }

    @Test
    fun quickContextTemplateExamplePassesTheParser() {
        val examples = JSONObject(File("src/main/assets/ai-templates/templates_examples.json").readText()).getJSONObject("examples")
        val e = examples.getJSONObject(NewsAiRules.TASK_QUICK_CONTEXT)
        val context = QuickContextBuilder.parse(e.getString("output_example"), e.getString("prompt_filled"), "es", "es")
        assertNotNull(context)
        assertTrue(context!!.points.isNotEmpty())
        assertEquals(0, context.dropped)
    }
}
