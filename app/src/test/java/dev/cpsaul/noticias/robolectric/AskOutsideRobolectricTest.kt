package dev.cpsaul.noticias.robolectric

import dev.cpsaul.noticias.ai.AIException
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.WebAskStatus
import dev.cpsaul.noticias.ai.WebLink
import dev.cpsaul.noticias.ai.WebSearchQuery
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.remote.OutsideSearch
import dev.cpsaul.noticias.data.repository.NewsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files

/** 2.3.0: el camino entero de «Buscar también fuera»: buscar, bajar, preguntar y comprobar. */
@RunWith(RobolectricTestRunner::class)
class AskOutsideRobolectricTest {

    private lateinit var db: NewsDatabase
    private val urls = mutableListOf<String>()
    private val asked = mutableListOf<AITaskType>()

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
    }

    @After
    fun tearDown() = db.close()

    private val sentence = "El plan anterior costó 30 millones de euros, según el informe del Tribunal de Cuentas publicado en marzo."
    private val html = "<html><body><article>" + (1..5).joinToString("") { "<p>$sentence Se revisaron todos los contratos del apartado $it.</p>" } + "</article></body></html>"

    private fun repository(answer: String, search: AIResult<List<WebLink>>?): NewsRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            urls += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(html.toResponseBody(null)).build()
        }.build()
        val ai = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> {
                asked += task
                return AIResult.Success(answer, ExecutionTarget.CHATGPT_OAUTH)
            }
            override suspend fun searchWeb(query: WebSearchQuery): AIResult<List<WebLink>>? = search
        }
        val images = ImageDiskCache(Files.createTempDirectory("ask").toFile().apply { deleteOnExit() })
        return NewsRepository(
            dao = db.newsDao(), fetcher = FeedNetworkFetcher(httpClient = client, imageDiskCache = images), imageDiskCache = images,
            factCheckRepository = FactCheckRepository(db.newsDao()), aiConnector = ai, outputLanguage = { "es" },
            outsideSearch = OutsideSearch(client)
        )
    }

    private val article = RobolectricDb.article(id = "a", title = "El Gobierno aprueba el plan", body = "El plan se aprobó el martes.")
    private val links = AIResult.Success(listOf(WebLink("https://www.tcu.es/informe")), ExecutionTarget.CHATGPT_OAUTH)
    private fun json(text: String) = """{"puntos":[{"texto":"$text","fuente":1,"cita":"El plan anterior costó 30 millones de euros"}]}"""

    @Test
    fun answersOnlyWithTheDownloadedPage() = runBlocking {
        val res = repository(json("El plan anterior costó 30 millones de euros."), links).askOutside(article, "¿Cuánto costó el anterior?", emptyList())
        val web = (res as AIResult.Success).data
        assertEquals(WebAskStatus.ANSWERED, web.status)
        assertEquals("tcu.es", web.points.single().page.outlet)
        assertTrue((asked.single() as AITaskType.AskWeb).pages.single().text.contains("30 millones"))
    }

    @Test
    fun aFigureThatIsNotInThePageIsNotShown() = runBlocking {
        val res = repository(json("El plan anterior costó 45 millones de euros."), links).askOutside(article, "¿Cuánto costó?", emptyList())
        assertEquals(WebAskStatus.UNVERIFIED, (res as AIResult.Success).data.status)
    }

    @Test
    fun aFailedSearchIsAnErrorAndNobodyElseSearches() = runBlocking {
        val res = repository("", AIResult.Error(AIException.RemoteError("ChatGPT: no"))).askOutside(article, "¿Cuánto costó?", emptyList())
        assertTrue(res is AIResult.Error)
        assertTrue(urls.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun withoutPagesTheAiIsNotAsked() = runBlocking {
        val none = AIResult.Success(emptyList<WebLink>(), ExecutionTarget.CHATGPT_OAUTH)
        val res = repository("", none).askOutside(article, "¿Cuánto costó?", emptyList())
        assertEquals(WebAskStatus.NOT_FOUND, (res as AIResult.Success).data.status)
        assertTrue(asked.isEmpty())
    }
}
