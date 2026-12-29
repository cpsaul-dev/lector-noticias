package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.DeepLError
import dev.cpsaul.noticias.ai.DeepLResult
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/** Sincronizar sin internet (1.34.0): se deja pronto y lo guardado no se toca. */
@RunWith(AndroidJUnit4::class)
class OfflineSyncRobolectricTest {
    private lateinit var db: NewsDatabase
    private val requests = AtomicInteger(0)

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

    /** Red de mentira: [answers] dice qué direcciones contestan (con un 503); las demás, sin respuesta. */
    private fun repository(online: Boolean = true, answers: (String) -> Boolean = { false }): NewsRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests.incrementAndGet()
            val url = chain.request().url.toString()
            if (!answers(url)) throw UnknownHostException(url)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(503)
                .message("Unavailable")
                .body("".toResponseBody(null))
                .build()
        }.build()
        val images = ImageDiskCache(Files.createTempDirectory("pulse-offline").toFile().apply { deleteOnExit() })
        val dao = db.newsDao()
        return NewsRepository(
            dao = dao,
            fetcher = FeedNetworkFetcher(httpClient = client, imageDiskCache = images),
            imageDiskCache = images,
            factCheckRepository = FactCheckRepository(dao),
            aiConnector = NoAi,
            deepLApiKey = { "clave:fx" },
            deepLConsent = { true },
            isOnline = { online }
        )
    }

    private fun addFeeds(count: Int) = runBlocking {
        repeat(count) { db.newsDao().upsertFeed(RobolectricDb.feed(id = "f$it")) }
    }

    @Test
    fun givesUpAfterAFewSilentFeedsAndKeepsSavedNews() = runBlocking {
        addFeeds(12)
        db.newsDao().insertNewArticles(listOf(RobolectricDb.article("a", "Guardada", "Texto", feedId = "f0")))

        val summary = repository().syncAllFeeds(syncOpenFactCheck = false, ignoreBackoff = true)

        assertTrue(summary.noConnection)
        assertTrue("Peticiones: ${requests.get()}", requests.get() <= NewsRepository.OFFLINE_AFTER_SILENT_FEEDS + 1)
        assertEquals(listOf("a"), db.newsDao().getExistingArticleIds())
    }

    @Test
    fun oneAnswerIsEnoughToKeepGoing() = runBlocking {
        addFeeds(12)
        val summary = repository(answers = { "/f0.xml" in it }).syncAllFeeds(syncOpenFactCheck = false, ignoreBackoff = true)

        assertFalse(summary.noConnection)
        assertEquals(12, requests.get())
    }

    /** Una fuente lenta contesta cuando las demás ya parecían «sin internet»: no se salta ninguna. */
    @Test
    fun aSlowAnswerDoesNotSkipTheOtherFeeds() = runBlocking {
        addFeeds(12)
        val slow = { url: String -> ("/f0.xml" in url).also { if (it) Thread.sleep(500) } }
        val progress = mutableListOf<Pair<Int, Int>>()
        val summary = repository(answers = slow).syncAllFeeds(
            syncOpenFactCheck = false,
            ignoreBackoff = true,
            onProgress = { done, total -> progress += done to total }
        )

        assertFalse(summary.noConnection)
        assertEquals(12, requests.get())
        assertEquals("El avance sube de una en una y llega al total", (1..12).map { it to 12 }, progress)
    }

    @Test
    fun deepLIsNotCalledOffline() = runBlocking {
        val res = repository(online = false).translateBlocksWithDeepL("a", listOf("Guten Tag"), "es")
        assertEquals(DeepLError.NETWORK, (res as DeepLResult.Failure).error)
    }
}
