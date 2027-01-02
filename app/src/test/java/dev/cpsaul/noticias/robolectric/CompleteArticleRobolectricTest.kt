package dev.cpsaul.noticias.robolectric

import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files

/** 1.42.0: los artículos ya guardados a medias se completan al abrirlos. */
@RunWith(RobolectricTestRunner::class)
class CompleteArticleRobolectricTest {

    private lateinit var db: NewsDatabase
    private var requests = 0

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
    }

    @After
    fun tearDown() = db.close()

    private object NoAi : AIHubConnector {
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
            AIResult.Success("", ExecutionTarget.DETERMINISTIC_FALLBACK)
    }

    private fun repository(page: String, charset: String = "UTF-8"): NewsRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(page.toByteArray(charset(charset)).toResponseBody(null)).build()
        }.build()
        val images = ImageDiskCache(Files.createTempDirectory("pulse-full").toFile().apply { deleteOnExit() })
        return NewsRepository(
            dao = db.newsDao(),
            fetcher = FeedNetworkFetcher(httpClient = client, imageDiskCache = images),
            imageDiskCache = images,
            factCheckRepository = FactCheckRepository(db.newsDao()),
            aiConnector = NoAi
        )
    }

    private val excerpt = "El Gobierno presenta los presupuestos ante el Congreso tras meses de negociación con sus socios.\n\nSeguir leyendo"

    private fun save(body: String) = runBlocking {
        val article = RobolectricDb.article(id = "a", title = "Presupuestos", body = body)
        db.newsDao().upsertFeed(RobolectricDb.feed())
        db.newsDao().upsertArticles(listOf(article))
        article
    }

    @Test
    fun aCutArticleIsCompletedAndSaved() = runBlocking {
        val article = save(excerpt)
        val paragraphs = (1..20).joinToString("") { "<p>Apartado $it de los presupuestos que el Gobierno lleva al Congreso tras la negociación con sus socios.</p>" }
        assertNotNull(repository("<article>$paragraphs</article>").completeArticle(article))
        val stored = db.newsDao().getArticleById("a")!!
        assertTrue(stored.contentMarkdown.contains("Apartado 20"))
        assertEquals(article.title, stored.title)
    }

    @Test
    fun aCookieWallDoesNotReplaceTheText() = runBlocking {
        val article = save(excerpt)
        val wall = (1..20).joinToString("") { "<p>Utilizamos cookies propias y de terceros para mostrar publicidad personalizada, párrafo $it.</p>" }
        assertNull(repository("<main>$wall</main>").completeArticle(article))
        assertEquals(excerpt, db.newsDao().getArticleById("a")!!.contentMarkdown)
    }

    private val story = (1..20).map { "Párrafo $it: Irán amplía la presión sobre el tráfico marítimo del golfo Pérsico y de Omán." }
    private val latinPage = "<head><meta charset=\"iso-8859-15\"></head><article>" + story.joinToString("") { "<p>$it</p>" } + "</article>"
    private val brokenStory = story.joinToString("\n\n").replace(Regex("[áéíóú]"), "\uFFFD")

    @Test
    fun brokenAccentsAreRepairedOnOpen() = runBlocking {
        val article = save(brokenStory)
        assertNotNull(repository(latinPage, "ISO-8859-15").completeArticle(article))
        val body = db.newsDao().getArticleById("a")!!.contentMarkdown
        assertTrue(body, body.contains("Irán amplía la presión sobre el tráfico marítimo del golfo Pérsico y de Omán"))
        assertFalse(body, body.contains('\uFFFD'))
    }

    @Test
    fun brokenAccentsAreRepairedInTheBackgroundAndAskedForOnce() = runBlocking {
        save(brokenStory)
        val repaired = repository(latinPage, "ISO-8859-15")
        assertEquals(1, repaired.repairBrokenTexts())
        assertFalse(db.newsDao().getArticleById("a")!!.contentMarkdown.contains('\uFFFD'))
        assertEquals(0, repaired.repairBrokenTexts())
        assertEquals(1, requests)
    }

    @Test
    fun aBrokenArticleWhosePageIsGoneStaysAsItWas() = runBlocking {
        save(brokenStory)
        val repository = repository("<article><p>Página no encontrada.</p></article>")
        assertEquals(0, repository.repairBrokenTexts())
        assertEquals(0, repository.repairBrokenTexts())
        assertEquals(1, requests)
        assertEquals(brokenStory, db.newsDao().getArticleById("a")!!.contentMarkdown)
    }

    @Test
    fun aCompleteArticleIsNotAskedForAgain() = runBlocking {
        val article = save("Un texto completo de la noticia, con todos sus datos. ".repeat(40))
        assertNull(repository("").completeArticle(article))
        assertEquals(0, requests)
    }
}
