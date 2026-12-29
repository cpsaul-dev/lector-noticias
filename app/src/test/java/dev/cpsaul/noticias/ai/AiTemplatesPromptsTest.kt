package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.learning.engine.VariantChunker
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Las plantillas de `assets/ai-templates/` deben ser el prompt que la app envía de verdad,
 * cada acción rápida debe tener su botón y cada `output_example` debe pasar por el parser
 * que usa la app con esa respuesta.
 */
class AiTemplatesPromptsTest {

    private val dir = File("src/main/assets/ai-templates")
    private val templates = JSONObject(File(dir, "templates_empty.json").readText()).getJSONObject("templates")
    private val examples = JSONObject(File(dir, "templates_examples.json").readText()).getJSONObject("examples")
    private val placeholder = Regex("""\$\{[a-z_]+\}""")

    private fun fill(template: String, values: Map<String, String>): String =
        values.entries.fold(template) { acc, (k, v) -> acc.replace("\${$k}", v) }

    private val readerTasks: Map<String, AITaskType> by lazy {
        val sources = listOf(StorySourceItem("A", "t", "l"), StorySourceItem("B", "t", "l"), StorySourceItem("C", "t", "l"))
        linkedMapOf(
            NewsAiRules.TASK_SUMMARIZE to AITaskType.Summarize("a", "x", outputLanguageCode = "de"),
            NewsAiRules.TASK_QUICK_TRANSLATE to AITaskType.QuickAction(ActionKind.TRANSLATE, "x", "de"),
            NewsAiRules.TASK_QUICK_CONTEXT to AITaskType.TopicTimeline("a", List(3) { TimelineItem("A", "2026-12-0${it + 1}", "t", "l") }, 3, "de"),
            NewsAiRules.TASK_QUICK_ASK to AITaskType.AskArticle("a", "q", "x", "de"),
            NewsAiRules.TASK_CONTRAST to AITaskType.ContrastSources("c", sources, "de"),
            NewsAiRules.TASK_STORY_SUMMARY to AITaskType.SummarizeStory("s", sources, "de")
        )
    }

    @Test
    fun readerTemplatesAreTheExactPromptTheAppSends() {
        readerTasks.forEach { (taskId, task) ->
            val spec = AiPromptBuilder.build(task)
            assertEquals("$taskId: taskId", taskId, spec.taskId)
            val t = templates.getJSONObject(taskId)
            val filled = fill(
                t.getString("system"),
                mapOf("output_language" to "German", "figures_label" to AiPromptBuilder.figuresLabel("de"), "sources_count" to "3", "items_count" to "3", "open_item" to "3")
            )
            assertEquals("$taskId: system", spec.systemPrompt, filled)
            assertEquals("$taskId: max_output_tokens", spec.maxOutputTokens, t.getInt("max_output_tokens"))
            assertEquals("$taskId: expects_json", spec.expectJson, t.optBoolean("expects_json", false))
        }
    }

    /** Cada trozo literal de las plantillas de Aprender debe estar en LinguisticService. */
    @Test
    fun learningTemplatesMatchLinguisticService() {
        val source = File("src/main/java/dev/cpsaul/noticias/learning/ai/LinguisticService.kt").readText()
            .replace(Regex(""""\s*\+\s*""""), "")
        listOf(
            NewsAiRules.TASK_LEARN_WORD, NewsAiRules.TASK_LEARN_SENTENCE, NewsAiRules.TASK_LEARN_TRANSLATE,
            NewsAiRules.TASK_LEARN_ADAPT, NewsAiRules.TASK_LEARN_QUESTIONS,
            NewsAiRules.TASK_LEARN_GRAMMAR, NewsAiRules.TASK_LEARN_WRITING, NewsAiRules.TASK_LEARN_PICK_WORDS
        ).forEach { taskId ->
            val system = templates.getJSONObject(taskId).getString("system")
            val pieces = system.split(placeholder).flatMap { it.split(". ", ": ") }
                .map { it.trim().removeSuffix(".").trim() }
                .filter { it.length >= 8 }
            assertTrue("$taskId: sin texto que comparar", pieces.isNotEmpty())
            pieces.forEach { piece ->
                assertTrue("$taskId: «$piece» no está en LinguisticService", source.contains(piece))
            }
        }
        mapOf(
            NewsAiRules.TASK_LEARN_WORD to 384,
            NewsAiRules.TASK_LEARN_SENTENCE to 448,
            NewsAiRules.TASK_LEARN_QUESTIONS to 640,
            NewsAiRules.TASK_LEARN_GRAMMAR to 384,
            NewsAiRules.TASK_LEARN_WRITING to 640,
            NewsAiRules.TASK_LEARN_PICK_WORDS to 1024
        ).forEach { (taskId, tokens) ->
            assertEquals("$taskId: max_output_tokens", tokens, templates.getJSONObject(taskId).getInt("max_output_tokens"))
            assertTrue("$taskId: LinguisticService ya no usa $tokens tokens", source.contains("maxOutputTokens = $tokens"))
        }
    }

    /** Cada acción rápida tiene botón en el lector y una tarea declarada a Núcleo. */
    @Test
    fun everyQuickActionHasButtonAndTask() {
        val screens = File("src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt").readText()
        ActionKind.values().forEach { kind ->
            assertTrue("$kind: no hay botón en NewsScreens", screens.contains("onQuickAction(ActionKind.${kind.name})"))
            val taskId = AiPromptBuilder.build(AITaskType.QuickAction(kind, "x")).taskId
            assertTrue("$kind: tarea $taskId sin plantilla", templates.has(taskId))
        }
    }

    @Test
    fun promptsUseTheRequestedOutputLanguage() {
        val en = AiPromptBuilder.build(AITaskType.Summarize("a", "x", outputLanguageCode = "en")).systemPrompt
        assertTrue(en.contains("Write in English"))
        assertTrue(en.contains("Figures and deadlines:"))
        val de = AiPromptBuilder.build(AITaskType.QuickAction(ActionKind.TRANSLATE, "x", "de")).systemPrompt
        assertTrue(de.contains("into German"))
        val override = AiPromptBuilder.build(AITaskType.QuickAction(ActionKind.TRANSLATE, "x", "de"), outputLanguageCode = "en")
        assertTrue(override.systemPrompt.contains("into English"))
        val contrast = AiPromptBuilder.build(AITaskType.ContrastSources("c", listOf(StorySourceItem("A", "t", "l")))).systemPrompt
        assertTrue(contrast.contains(AiPromptBuilder.CONTRAST_JSON_SHAPE))
    }

    @Test
    fun filledExamplesHaveNoPlaceholders() {
        examples.keys().forEach { task ->
            val e = examples.getJSONObject(task)
            assertFalse("$task: system_filled conserva marcadores", placeholder.containsMatchIn(e.getString("system_filled")))
            assertTrue("$task: falta output_example", e.optString("output_example").isNotBlank())
        }
    }

    /** La respuesta de ejemplo del contraste pasa por el mismo parser y sus citas están en los textos. */
    @Test
    fun contrastExampleOutputHasCheckedQuotes() {
        val e = examples.getJSONObject(NewsAiRules.TASK_CONTRAST)
        val raw = e.getString("output_example")
        val blocks = e.getString("prompt_filled").lines().drop(1).dropLast(1).joinToString("\n").split("\n\n")
        val candidates = blocks.mapIndexed { index, block ->
            val lines = block.lines()
            val source = lines[0].substringAfter("Source: ")
            val title = lines[1].substringAfter("Headline: ")
            val text = lines[2].substringAfter("Text: ")
            ContrastCandidate(
                number = index + 1,
                sourceName = source,
                article = dev.cpsaul.noticias.data.local.ArticleEntity(
                    id = "a$index", feedId = "f$index", title = title, contentMarkdown = text,
                    url = "https://example.org/$index", publishedAt = 0L
                )
            )
        }
        listOf(raw, "```json\n$raw\n```").forEach { response ->
            val contrast = SourceContrastBuilder.parse(response, candidates)
            assertTrue("No se pudo leer el ejemplo", contrast != null)
            assertEquals(3, contrast!!.views.count { it.quote != null })
            assertEquals(1, contrast.views.count { it.here != null })
            assertEquals(0, contrast.dropped)
        }
    }

    /** La respuesta de ejemplo de «Contexto» pasa por el mismo comprobador que usa la app. */
    @Test
    fun timelineExampleOutputPassesTheChecker() {
        val e = examples.getJSONObject(NewsAiRules.TASK_QUICK_CONTEXT)
        val blocks = e.getString("prompt_filled").lines().drop(1).dropLast(1).joinToString("\n").split("\n\n")
        val entries = blocks.mapIndexed { index, block ->
            val lines = block.lines()
            TimelineEntry(
                number = index + 1,
                article = dev.cpsaul.noticias.data.local.ArticleEntity(
                    id = "a$index", feedId = "f", title = lines[2].substringAfter("Headline: "), contentMarkdown = lines[3].substringAfter("Text: "),
                    url = "https://example.org/$index", publishedAt = 0L
                ),
                sourceName = lines[0].substringAfter("Source: "),
                isCurrent = index == blocks.lastIndex
            )
        }
        val timeline = TopicTimelineBuilder.parse(e.getString("output_example"), entries, "es")!!
        assertEquals(0, timeline.dropped)
        assertTrue(timeline.entries.all { it.sentence != null && it.quote != null })
    }

    /** La respuesta de ejemplo de «Preguntar» pasa por el mismo comprobador que usa la app. */
    @Test
    fun askExampleOutputPassesTheChecker() {
        val e = examples.getJSONObject(NewsAiRules.TASK_QUICK_ASK)
        val prompt = e.getString("prompt_filled")
        val article = prompt.substringAfter(">>>\n").substringBefore("\n<<<FIN-").removePrefix("Title: ")
        val question = prompt.substringAfterLast("Question: ")
        val turn = ArticleQuestions.parse(e.getString("output_example"), question, article, "es", "es")
        assertEquals(AskStatus.ANSWERED, turn?.status)
    }

    @Test
    fun variantExampleOutputsPassChunkParser() {
        listOf(NewsAiRules.TASK_LEARN_TRANSLATE, NewsAiRules.TASK_LEARN_ADAPT).forEach { taskId ->
            val e = examples.getJSONObject(taskId)
            val line = Regex("""^(s_(\d+)_\d+): (.*)$""")
            val sentences = e.getString("prompt_filled").lines().mapNotNull { line.matchEntire(it) }.map {
                VariantChunker.SourceSentence(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3])
            }
            val chunk = VariantChunker.Chunk(0, sentences.map { it.paragraphIndex }.distinct(), sentences)
            assertEquals("$taskId: max_output_tokens del tramo", VariantChunker.maxOutputTokensFor(chunk), e.getInt("max_output_tokens"))
            val parsed = VariantChunker.parseChunk(e.getString("output_example"), chunk, expectTitle = true)
            assertTrue("$taskId: $parsed", parsed is VariantChunker.ChunkParseResult.Valid)
        }
    }

    @Test
    fun summaryExampleHasThreeBulletsAndFigures() {
        val out = examples.getJSONObject(NewsAiRules.TASK_SUMMARIZE).getString("output_example")
        val (bullets, figures) = out.split(AiPromptBuilder.figuresLabel("es")).let { it[0] to it.getOrElse(1) { "" } }
        assertEquals(3, bullets.lines().count { it.startsWith("- ") })
        assertTrue(figures.lines().any { it.startsWith("- ") })
    }

    @Test
    fun learningJsonExamplesHaveRequiredKeys() {
        mapOf(
            NewsAiRules.TASK_LEARN_WORD to listOf("lemma", "contextualTranslation", "partOfSpeech"),
            NewsAiRules.TASK_LEARN_SENTENCE to listOf("translation", "grammarExplanation")
        ).forEach { (taskId, keys) ->
            val json = JSONObject(examples.getJSONObject(taskId).getString("output_example"))
            keys.forEach { assertTrue("$taskId: falta $it", json.optString(it).isNotBlank()) }
        }
        val q = examples.getJSONObject(NewsAiRules.TASK_LEARN_QUESTIONS)
        val article = q.getString("prompt_filled")
        val questions = JSONObject(q.getString("output_example")).getJSONArray("questions")
        assertEquals(2, questions.length())
        for (i in 0 until questions.length()) {
            val item = questions.getJSONObject(i)
            assertTrue("evidenceSpan no literal", article.contains(item.getString("evidenceSpan")))
            assertTrue(item.getInt("correctIndex") in 0 until item.getJSONArray("options").length())
        }
    }

    @Test
    fun grammarAndWritingExamplesPassTheParsers() {
        val g = examples.getJSONObject(NewsAiRules.TASK_LEARN_GRAMMAR)
        val sentence = g.getString("prompt_filled").lines().first { it.startsWith("Sentence: ") }.removePrefix("Sentence: ")
        val exercise = dev.cpsaul.noticias.learning.engine.PracticeParsing.parseGrammar(g.getString("output_example"), sentence)
        assertTrue("aprender_gramatica: el ejemplo no pasa el parser", exercise != null)
        val w = examples.getJSONObject(NewsAiRules.TASK_LEARN_WRITING)
        val feedback = dev.cpsaul.noticias.learning.engine.PracticeParsing.parseWriting(w.getString("output_example"))
        assertTrue("aprender_escribir: el ejemplo no pasa el parser", feedback != null && feedback.corrections.isNotEmpty())
    }

    @Test
    fun pickWordsExamplePassesTheFilter() {
        val p = examples.getJSONObject(NewsAiRules.TASK_LEARN_PICK_WORDS)
        val text = p.getString("prompt_filled").lines().drop(1).dropLast(1).joinToString("\n")
        val picks = dev.cpsaul.noticias.learning.engine.StudyWordPicks.parse(p.getString("output_example"), text, emptySet())
        assertEquals("aprender_elegir_palabras: el ejemplo debe dar 5 palabras", 5, picks.size)
    }

    @Test
    fun translationExampleIsCleanText() {
        val out = examples.getJSONObject(NewsAiRules.TASK_QUICK_TRANSLATE).getString("output_example")
        assertEquals(out.trim(), ArticleTranslationBlocks.clean(out).trim())
    }
}
