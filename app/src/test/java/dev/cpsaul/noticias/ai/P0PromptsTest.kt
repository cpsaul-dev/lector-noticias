package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 en los prompts (guía de verificación, V9.2, V9.10): todas las tareas que escriben sobre una
 * noticia llevan la regla de no inventar y ninguna pide la orientación de un medio.
 */
class P0PromptsTest {

    private val sources = listOf(StorySourceItem("A", "t", "l"), StorySourceItem("B", "t", "l"))
    private val texts = listOf(
        SourceText(1, "Diario Uno", "Titular abierto", "Texto abierto", "https://uno.example/a", 1_796_000_000_000L),
        SourceText(2, "El Valle", "Titular del Valle", "Texto del Valle", "https://valle.example/b", 1_795_000_000_000L),
        SourceText(3, "Norte", "Solo titular", "", "https://news.google.com/rss/articles/CBMi123", 1_795_000_000_000L),
        SourceText(4, "Verificador", "Bulo sobre la ley", "", "https://verificador.example/c", 0L, isFactCheck = true, verdict = "Falso")
    )
    private val newsTasks = listOf(
        AITaskType.Summarize("a", "x", outputLanguageCode = "es"),
        AITaskType.RelatedNews("a", texts, outputLanguageCode = "es"),
        AITaskType.ContrastSources("c", texts, "es"),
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

    /** 2.10.0 (Saúl): la app no filtra ni comprueba; manda textos y enlaces, y las reglas van en el prompt. */
    @Test
    fun theAiGetsTextsLinksAndTheRules() {
        listOf(newsTasks[1], newsTasks[2]).forEach { task ->
            val spec = AiPromptBuilder.build(task)
            assertTrue(spec.expectJson)
            listOf("nobody has filtered them", "You decide which ones matter", "Never use [1] as \"fuente\"", "empty")
                .forEach { assertTrue("falta «$it»", spec.systemPrompt.contains(it)) }
            listOf(
                "[1] Source: Diario Uno\nPublished: 2026-11-30\nLink: https://uno.example/a\nHeadline: Titular abierto\nText: Texto abierto",
                "[3] Source: Norte\nPublished: 2026-11-18\nHeadline: Solo titular\n",
                "[4] Fact-check: Verificador\nLink: https://verificador.example/c\nVerdict: Falso\nHeadline: Bulo sobre la ley"
            ).forEach { assertTrue("falta «$it» en ${spec.userPrompt}", spec.userPrompt.contains(it)) }
        }
        val contrast = AiPromptBuilder.build(newsTasks[2]).systemPrompt
        assertTrue(contrast.contains(AiPromptBuilder.CONTRAST_JSON_SHAPE))
        assertTrue(contrast.contains("copied word for word from that text, in its original language"))
        assertTrue(contrast.contains("Do not say who is right"))
        // 2.10.1 (Saúl): tiene que aportar algo interesante sobre esta noticia, no repetirla ni decir lo que ya se supone.
        listOf("First write \"articulo\"", "another outlet telling the same event", "if anyone could guess it", "without giving a reason or a fact", "if you cannot write it, leave the whole item out", "return \"visiones\" empty")
            .forEach { assertTrue("falta «$it»", contrast.contains(it)) }
        val related = AiPromptBuilder.build(newsTasks[1]).systemPrompt
        assertTrue(related.contains(AiPromptBuilder.RELATED_JSON_SHAPE))
        assertTrue(related.contains("if there are not at least 3 clear steps, leave it empty"))
    }

    /** Con el modelo del móvil los textos se recortan para que quepan. */
    @Test
    fun theCompactPromptFitsInThePhoneModel() {
        val long = List(17) { SourceText(it + 1, "Medio $it", "Titular $it", if (it < 10) "Frase larga de prueba. ".repeat(400) else "", "https://m$it.example/a", 1_796_000_000_000L) }
        assertTrue(AiPromptBuilder.build(AITaskType.RelatedNews("a", long, compact = true)).userPrompt.length < 8_000)
        assertTrue(AiPromptBuilder.build(AITaskType.RelatedNews("a", long)).userPrompt.length > 14_000)
    }

    @Test
    fun thePlanAsksForMissingViewsOrForBackground() {
        val contrast = AiPromptBuilder.build(AITaskType.PlanSearch("a", "Titular", "Texto", forContrast = true))
        assertEquals(NewsAiRules.TASK_CONTRAST, contrast.taskId)
        assertTrue(contrast.systemPrompt.contains("Search for the disagreement, not for the event of the day"))
        assertTrue(contrast.systemPrompt.contains("at least two searches are in English"))
        assertTrue(contrast.userPrompt.contains("Title: Titular"))
        val context = AiPromptBuilder.build(AITaskType.PlanSearch("a", "Titular", "Texto", forContrast = false))
        assertEquals(NewsAiRules.TASK_QUICK_CONTEXT, context.taskId)
        assertTrue(context.systemPrompt.contains("Do not search for the event the article reports"))
        assertTrue(contrast.expectJson && context.expectJson)
    }
}
