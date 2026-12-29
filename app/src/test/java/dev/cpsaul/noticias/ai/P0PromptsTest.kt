package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 en los prompts (guía de verificación, V9.2, V9.10): todas las tareas que escriben sobre una
 * noticia llevan la regla de no inventar, ninguna pide la orientación de un medio y Contexto
 * solo usa las noticias que la app ha bajado.
 */
class P0PromptsTest {

    private val sources = listOf(StorySourceItem("A", "t", "l"), StorySourceItem("B", "t", "l"))
    private val newsTasks = listOf(
        AITaskType.Summarize("a", "x", outputLanguageCode = "es"),
        AITaskType.TopicTimeline("a", listOf(TimelineItem("A", "2026-12-01", "t", "l"), TimelineItem("B", "2026-12-08", "t", "l")), 2, "es"),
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
    fun timelineLeavesDatesAndLinksToTheAppAndForbidsLinkingNews() {
        val spec = AiPromptBuilder.build(newsTasks[1])
        assertEquals(NewsAiRules.TASK_QUICK_CONTEXT, spec.taskId)
        assertTrue(spec.expectJson)
        assertTrue(spec.systemPrompt.contains(AiPromptBuilder.TIMELINE_JSON_SHAPE))
        assertTrue(spec.systemPrompt.contains("[2] is the one the reader has open"))
        assertTrue(spec.systemPrompt.contains("never say that one thing caused or led to another"))
        assertTrue(spec.userPrompt.contains("[1] Source: A\nPublished: 2026-12-01"))
    }
}
