package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.DeepLError
import dev.cpsaul.noticias.ai.DeepLResult
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.OnDeviceError
import dev.cpsaul.noticias.ai.OnDeviceResult
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 1.38.0: traducir en el móvil con la caché de Room real y un ML Kit simulado. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTranslationRobolectricTest {

    private object NoAi : AIHubConnector {
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
            AIResult.Success("", ExecutionTarget.DETERMINISTIC_FALLBACK)
    }

    private lateinit var db: NewsDatabase
    private val fake = FakeOnDeviceTranslator("de", "es")

    private val blocks = listOf(
        "Titular",
        "## Ein Titel\n\nErster Absatz.\n\n- Punkt eins\n- Punkt zwei\n1. Nummer\n> Zitat"
    )

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
        runBlocking {
            db.newsDao().upsertFeed(RobolectricDb.feed())
            db.newsDao().upsertArticles(listOf(RobolectricDb.article(id = "a", title = "Titular", body = "x")))
        }
    }

    @After
    fun tearDown() = db.close()

    private fun repository() = NewsRepository(
        dao = db.newsDao(),
        fetcher = FeedNetworkFetcher(),
        imageDiskCache = ImageDiskCache(File(RobolectricDb.context().cacheDir, "img")),
        factCheckRepository = FactCheckRepository(db.newsDao()),
        aiConnector = NoAi,
        onDeviceTranslator = fake
    )

    private fun translate(source: String = "de") =
        runBlocking { repository().translateBlocksOnDevice("a", blocks, source, "es") }

    @Test
    fun keepsMarkdownAndParagraphs() {
        val res = translate() as OnDeviceResult.Success
        assertEquals("[es] Titular", res.texts[0])
        assertEquals(
            "## [es] Ein Titel\n\n[es] Erster Absatz.\n\n- [es] Punkt eins\n- [es] Punkt zwei\n1. [es] Nummer\n> [es] Zitat",
            res.texts[1]
        )
    }

    @Test
    fun secondTimeComesFromItsOwnCacheAndNeverAsDeepL() {
        val first = translate()
        fake.translated.clear()
        fake.languages.clear()
        assertEquals(first, translate())
        assertTrue(fake.translated.isEmpty())
        val deepL = runBlocking { repository().translateBlocksWithDeepL("a", blocks, "es", cacheOnly = true) }
        assertEquals(DeepLResult.Failure(DeepLError.NETWORK), deepL)
    }

    @Test
    fun saysWhichLanguageIsMissing() {
        fake.languages -= "de"
        assertEquals(OnDeviceResult.Failure(OnDeviceError.MISSING_LANGUAGE, setOf("de")), translate())
        assertTrue(fake.translated.isEmpty())
    }

    @Test
    fun doesNotGuessAnUnknownLanguage() {
        assertEquals(OnDeviceResult.Failure(OnDeviceError.UNKNOWN_LANGUAGE), translate(source = "unknown"))
    }

    @Test
    fun aFailureHalfwayLeavesNothingTranslated() {
        fake.onTranslate = { if (it == "Punkt zwei") error("fallo") }
        assertEquals(OnDeviceError.FAILED, (translate() as OnDeviceResult.Failure).error)
        fake.onTranslate = {}
        fake.translated.clear()
        translate()
        assertTrue("El titular no se guardó a medias", "Titular" in fake.translated)
    }

    @Test
    fun cancellingIsNotAnError() {
        fake.onTranslate = { throw CancellationException("detenido") }
        try {
            translate()
            fail("La cancelación debe propagarse")
        } catch (_: CancellationException) {
        }
    }
}
