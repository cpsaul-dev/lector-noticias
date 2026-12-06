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
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Las noticias de antes de la 1.3.2 que perdieron la foto la recuperan mirando su página. */
@RunWith(RobolectricTestRunner::class)
class OldImagesRecoveryRobolectricTest {

    private lateinit var db: NewsDatabase
    private lateinit var server: MockWebServer
    private lateinit var repository: NewsRepository
    private val responses = ConcurrentHashMap<String, () -> MockResponse>()
    private val pageRequests = ConcurrentHashMap<String, Int>()

    private object NoAi : AIHubConnector {
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
            AIResult.Success("", ExecutionTarget.DETERMINISTIC_FALLBACK)
    }

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                pageRequests.merge(path, 1, Int::plus)
                return responses[path]?.invoke() ?: MockResponse.Builder().code(404).build()
            }
        }
        server.start()
        val cache = ImageDiskCache(File(RobolectricDb.context().cacheDir, "old-img-${System.nanoTime()}"))
        repository = NewsRepository(
            dao = db.newsDao(),
            fetcher = FeedNetworkFetcher(imageDiskCache = cache),
            imageDiskCache = cache,
            factCheckRepository = FactCheckRepository(db.newsDao()),
            aiConnector = NoAi
        )
    }

    @After
    fun tearDown() {
        db.close()
        runCatching { server.close() }
    }

    private fun page(html: String): () -> MockResponse = { MockResponse.Builder().code(200).body(html).build() }

    @Test
    fun lostPhotosComeBackFromTheArticlePage() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeeds(listOf(RobolectricDb.feed()))
        responses["/con-foto"] = page("""<html><head><meta property="og:image" content="/foto.jpg"></head><body>x</body></html>""")
        responses["/sin-foto"] = page("<html><head></head><body>Sin foto</body></html>")
        responses["/foto.jpg"] = {
            MockResponse.Builder().code(200).addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(byteArrayOf(9, 8, 7))).build()
        }
        fun old(id: String, path: String, localPath: String? = null) =
            RobolectricDb.article(id = id, title = id, body = "Texto").copy(
                url = server.url(path).toString(),
                imageLocalPath = localPath
            )
        dao.upsertArticles(
            listOf(
                old("a", "/con-foto", localPath = "/no/existe.img"),
                old("b", "/sin-foto"),
                old("c", "/caida")
            )
        )

        assertEquals(1, repository.recoverOldImages())

        val a = dao.getArticleById("a")!!
        assertEquals(server.url("/foto.jpg").toString(), a.imageUrl)
        assertTrue(File(a.imageLocalPath!!).exists())
        // Página sin foto o que ya no existe: marcada como mirada, no se vuelve a pedir.
        assertEquals("", dao.getArticleById("b")!!.imageUrl)
        assertEquals("", dao.getArticleById("c")!!.imageUrl)

        repository.recoverOldImages()
        assertEquals(1, pageRequests["/con-foto"])
        assertEquals(1, pageRequests["/sin-foto"])
        assertEquals(1, pageRequests["/caida"])
    }

    @Test
    fun withoutNetworkNothingIsMarkedAndItRetriesLater() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeeds(listOf(RobolectricDb.feed()))
        val closed = server.url("/x").toString()
        server.close()
        dao.upsertArticles(listOf(RobolectricDb.article(id = "d", title = "d", body = "Texto").copy(url = closed)))

        assertEquals(0, repository.recoverOldImages())
        assertNull(dao.getArticleById("d")!!.imageUrl)
    }
}
