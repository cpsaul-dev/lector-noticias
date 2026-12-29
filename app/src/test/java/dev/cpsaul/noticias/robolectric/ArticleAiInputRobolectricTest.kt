package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.AiPromptBuilder
import dev.cpsaul.noticias.ai.AiPromptSpec
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.NewsAiRules
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import dev.cpsaul.noticias.domain.engine.BriefingStory
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cada función de IA del lector, llamada como la llama la app (repositorio + Room reales), debe
 * mandar a la IA la información del artículo: titular, cuerpo, medio e idioma de salida.
 * El conector falso construye el prompt con [AiPromptBuilder] igual que AiHub y ChatGPT.
 */
@RunWith(AndroidJUnit4::class)
class ArticleAiInputRobolectricTest {

    private class CapturingConnector : AIHubConnector {
        val prompts = mutableListOf<AiPromptSpec>()
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> {
            prompts += AiPromptBuilder.build(task, redactForCloud = true)
            return AIResult.Success("Antwort ${prompts.size}", ExecutionTarget.CHATGPT_OAUTH)
        }
    }

    private lateinit var db: NewsDatabase
    private lateinit var connector: CapturingConnector
    private lateinit var repository: NewsRepository

    private val title = "Regierung beschließt Klimagesetz mit 1.250.000.000 Euro"
    private val body = "Die Bundesregierung hat am Montag ein neues Klimagesetz beschlossen.\n\n" +
        "Das Paket umfasst 1.250.000.000 Euro für den Ausbau der Netze bis 2030. Die Opposition kritisiert die Finanzierung.\n\n" +
        "Der Bundestag stimmt im März darüber ab."
    private val article = RobolectricDb.article(id = "a1", title = title, body = body)

    @Before
    fun setUp() = runBlocking {
        db = RobolectricDb.inMemory()
        connector = CapturingConnector()
        val tmp = File(RobolectricDb.context().cacheDir, "img-test").apply { mkdirs() }
        repository = NewsRepository(
            dao = db.newsDao(),
            fetcher = FeedNetworkFetcher(imageDiskCache = null),
            imageDiskCache = ImageDiskCache(tmp),
            factCheckRepository = FactCheckRepository(db.newsDao()),
            aiConnector = connector,
            outputLanguage = { "de" }
        )
        db.newsDao().upsertFeed(RobolectricDb.feed())
        db.newsDao().upsertArticles(listOf(article))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun summaryGetsTitleBodyFiguresAndLanguage() = runBlocking {
        repository.summarizeArticle(article)
        val prompt = connector.prompts.single()
        assertEquals(NewsAiRules.TASK_SUMMARIZE, prompt.taskId)
        assertTrue("falta el titular", prompt.userPrompt.contains("Title: $title"))
        assertTrue("falta el cuerpo", prompt.userPrompt.contains("Der Bundestag stimmt im März darüber ab."))
        assertTrue("la cifra se pierde al redactar para la nube", prompt.userPrompt.contains("1.250.000.000 Euro"))
        assertTrue(prompt.systemPrompt.contains("Write in German"))
        assertTrue(prompt.systemPrompt.contains("Zahlen und Fristen:"))
        // El resumen se guarda en Room para volver a mostrarlo.
        val stored = db.newsDao().getArticleById("a1")!!
        assertEquals("Antwort 1", stored.summary)
        // Guarda el idioma: con el móvil en alemán vale, en español hay que pedirlo otra vez.
        assertEquals("CHATGPT_OAUTH|de", stored.summaryOrigin)
        assertTrue(dev.cpsaul.noticias.ai.StoredSummary.isCurrent(stored, "de"))
        assertTrue(dev.cpsaul.noticias.ai.StoredSummary.isStale(stored, "es"))
    }

    /** «Contexto» manda el artículo y cada noticia con su medio, su fecha, su enlace y su texto. */
    @Test
    fun relatedNewsSendsTheArticleAndEveryStory() = runBlocking {
        val current = article.copy(publishedAt = 1_796_000_000_000L)
        val older = current.copy(id = "a0", title = "Erster Entwurf für das Klimagesetz", url = "https://orf.at/x", publishedAt = current.publishedAt - 10L * 86_400_000)
        val sources = listOf(current, older).mapIndexed { i, a -> dev.cpsaul.noticias.ai.SourceText.of(i + 1, a, "Medium $i") }
        repository.relatedNews(current, sources, compact = false)
        val prompt = connector.prompts.single()
        assertEquals(NewsAiRules.TASK_QUICK_CONTEXT, prompt.taskId)
        assertTrue(prompt.userPrompt.contains("[1] Source: Medium 0"))
        assertTrue(prompt.userPrompt.contains("Headline: $title"))
        assertTrue(prompt.userPrompt.contains("Die Opposition kritisiert die Finanzierung."))
        assertTrue(prompt.userPrompt.contains("[2] Source: Medium 1\nPublished: 2026-11-20\nLink: https://orf.at/x"))
        assertTrue(prompt.systemPrompt.contains("German"))
    }

    /** Si la IA contesta sin búsquedas que se puedan leer, se busca por el titular. */
    @Test
    fun planSearchFallsBackToTheHeadline() = runBlocking {
        val plan = (repository.planSearch(article, forContrast = true) as dev.cpsaul.noticias.ai.AIResult.Success).data
        assertEquals(NewsAiRules.TASK_CONTRAST, connector.prompts.single().taskId)
        assertEquals("de", plan.searches.single().language)
        assertTrue(title.startsWith(plan.searches.single().query.take(20)))
    }

    @Test
    fun translationSendsOnlyTheBlockAndCachesIt() = runBlocking {
        val block = "Die Opposition kritisiert die Finanzierung."
        repository.translateBlock("a1", block)
        repository.translateBlock("a1", block)
        val prompt = connector.prompts.single()
        assertEquals(NewsAiRules.TASK_QUICK_TRANSLATE, prompt.taskId)
        assertTrue(prompt.userPrompt.contains(block))
        assertFalse("el titular no va en cada bloque", prompt.userPrompt.contains("Title:"))
        assertTrue(prompt.systemPrompt.contains("into German"))
    }

    @Test
    fun storySummaryGetsEveryOutletTitleAndLead() = runBlocking {
        val other = RobolectricDb.article(
            id = "a2",
            feedId = "feed-2",
            title = "Klimagesetz: Opposition droht mit Klage",
            body = "Die Opposition will gegen das Klimagesetz klagen, weil die Finanzierung unklar sei.\n\nMehr folgt."
        )
        db.newsDao().upsertFeed(RobolectricDb.feed(id = "feed-2", title = "Die Presse"))
        db.newsDao().upsertArticles(listOf(other))
        val names = mapOf("feed-1" to "Der Standard", "feed-2" to "Die Presse")
        repository.summarizeStory(BriefingStory(lead = article, related = listOf(other))) { names.getValue(it.feedId) }
        val prompt = connector.prompts.single()
        assertEquals(NewsAiRules.TASK_STORY_SUMMARY, prompt.taskId)
        listOf("Source: Der Standard", "Source: Die Presse", "Headline: $title", "Headline: ${other.title}", "Die Opposition will gegen das Klimagesetz klagen")
            .forEach { assertTrue("falta «$it»", prompt.userPrompt.contains(it)) }
        assertTrue(prompt.systemPrompt.contains("2 different outlets"))
    }
}
