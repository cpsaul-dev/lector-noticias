package dev.cpsaul.noticias.robolectric

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import dev.cpsaul.noticias.domain.engine.FeedCategories
import dev.cpsaul.noticias.ui.screens.EditFeedDialog
import dev.cpsaul.noticias.ui.screens.FeedsManageScreen
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.data.local.ThemeMode
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Categorías estancas y edición de fuentes y categorías, con Room de verdad (SQLite de
 * Robolectric) y feeds servidos por MockWebServer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class FeedsAndCategoriesRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var db: NewsDatabase
    private lateinit var server: MockWebServer
    private lateinit var repository: NewsRepository

    private object NoAi : AIHubConnector {
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
            AIResult.Success("", ExecutionTarget.DETERMINISTIC_FALLBACK)
    }

    private val longText = "Texto completo suficiente para no tener que descargar la página del artículo. ".repeat(6)

    private fun rss(vararg items: Pair<String, String>) = """
        <rss version="2.0"><channel><title>F</title>
        ${items.joinToString("\n") { (guid, title) ->
            "<item><guid>$guid</guid><title>$title</title><link>https://example.invalid/$guid</link><description>$longText</description></item>"
        }}
        </channel></rss>
    """.trimIndent()

    private fun feed(id: String, category: String, path: String = "/$id.xml") =
        FeedEntity(id = id, title = id, url = server.url(path).toString(), category = category, lastSyncedAt = 0L)

    /** Cuerpo de cada feed por ruta: las fuentes se piden en paralelo y en cualquier orden. */
    private val bodies = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = bodies[request.url.encodedPath] ?: return MockResponse.Builder().code(404).build()
                return MockResponse.Builder().code(200).body(body).build()
            }
        }
        server.start()
        val cache = ImageDiskCache(File(RobolectricDb.context().cacheDir, "img-test"))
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
        server.close()
    }

    private fun categoryOf(articleTitle: String, feedId: String): String = runBlocking {
        val feeds = db.newsDao().getAllFeeds().associateBy { it.id }
        val article = db.newsDao().getAllArticlesOnce().single { it.title == articleTitle && it.feedId == feedId }
        feeds.getValue(article.feedId).category
    }

    @Test
    fun unaNoticiaQueTraenDosFuentesNoSeCuelaEnLaOtraCategoria() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeeds(listOf(feed("austria", "Austria"), feed("tecno", "Tecnología")))
        // El mismo guid en las dos fuentes (antes la segunda se quedaba la noticia de la primera).
        bodies["/austria.xml"] = rss("compartida" to "Compartida", "a1" to "Solo Austria")
        bodies["/tecno.xml"] = rss("compartida" to "Compartida", "t1" to "Solo Tecno")

        repository.syncAllFeeds(syncOpenFactCheck = false)

        val articles = dao.getAllArticlesOnce()
        assertEquals(4, articles.size)
        assertEquals(setOf("austria", "tecno"), articles.filter { it.title == "Compartida" }.map { it.feedId }.toSet())
        assertEquals("Austria", categoryOf("Solo Austria", "austria"))
        assertEquals("Tecnología", categoryOf("Solo Tecno", "tecno"))
        assertEquals("Austria", categoryOf("Compartida", "austria"))
        assertEquals("Tecnología", categoryOf("Compartida", "tecno"))

        // Una segunda sincronización no duplica nada ni cambia de dueño.
        repository.syncAllFeeds(syncOpenFactCheck = false)
        assertEquals(4, dao.getAllArticlesOnce().size)
    }

    @Test
    fun sincronizarNoDeshaceLaCategoriaQueEligioElUsuario() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeed(feed("orf", "Actualidad"))
        repository.updateFeed("orf", "ORF", "", "Austria")
        bodies["/orf.xml"] = rss("o1" to "Wien")

        repository.syncSingleFeed("orf")

        val saved = dao.getAllFeeds().single()
        assertEquals("Austria", saved.category)
        assertEquals("ORF", saved.title)
        assertTrue(saved.lastSyncedAt > 0L)
        assertEquals("Austria", categoryOf("Wien", "orf"))
    }

    @Test
    fun editarCategoria_renombraYEligeSusFuentes() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeeds(listOf(feed("a", "Austria"), feed("b", "Austria"), feed("c", "Tecnología")))

        // «Austria» pasa a llamarse «Österreich», se queda con a y c; b pasa a General.
        repository.saveCategory("Austria", "Österreich", setOf("a", "c"))

        val byId = dao.getAllFeeds().associate { it.id to it.category }
        assertEquals(mapOf("a" to "Österreich", "b" to FeedCategories.DEFAULT, "c" to "Österreich"), byId)

        // Nueva categoría con una fuente.
        repository.saveCategory(null, "Ciencia", setOf("b"))
        assertEquals("Ciencia", dao.getAllFeeds().single { it.id == "b" }.category)
    }

    @Test
    fun borrarCategoria_pasaSusFuentesAGeneralOLasElimina() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeeds(listOf(feed("a", "Austria"), feed("c", "Tecnología")))
        dao.upsertArticles(listOf(RobolectricDb.article("x", "X", "cuerpo", feedId = "c")))

        repository.deleteCategory("Austria", deleteFeeds = false)
        assertEquals(FeedCategories.DEFAULT, dao.getAllFeeds().single { it.id == "a" }.category)

        repository.deleteCategory("Tecnología", deleteFeeds = true)
        assertEquals(listOf("a"), dao.getAllFeeds().map { it.id })
        assertTrue(dao.getAllArticlesOnce().isEmpty())
    }

    @Test
    fun pantallaFuentes_ordenDeCategoriasYEditarCadaFuente() {
        val feeds = listOf(
            FeedEntity("orf", "ORF.at News", "https://rss.orf.at/news.xml", "Actualidad", lastSyncedAt = 0L),
            FeedEntity("std", "Der Standard · Inland", "https://www.derstandard.at/rss/inland", "Austria", lastSyncedAt = 0L)
        )
        var moved: Pair<String, Int>? = null
        compose.setContent {
            PulsoTheme(themeMode = ThemeMode.LIGHT) {
                FeedsManageScreen(
                    feeds = feeds,
                    isAddingFeed = false,
                    onBack = {},
                    onAddFeed = { _, _, _, _ -> },
                    onSyncFeed = {},
                    onDeleteFeed = {},
                    onImportOpml = {},
                    onImportOpmlUri = {},
                    onExportOpml = {},
                    categories = listOf("Austria", "Actualidad"),
                    onMoveCategory = { name, delta -> moved = name to delta }
                )
            }
        }

        compose.onNodeWithText("CATEGORÍAS").assertExists()
        compose.onAllNodesWithContentDescription("Bajar Austria").onFirst().performClick()
        assertEquals("Austria" to 1, moved)

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("ORF.at News"))
        compose.onAllNodesWithContentDescription("Editar ORF.at News").onFirst().assertExists()
    }

    @Test
    fun dialogoEditarFuente_eligeOtraCategoriaYGuarda() {
        val orf = FeedEntity("orf", "ORF.at News", "https://rss.orf.at/news.xml", "Actualidad", lastSyncedAt = 0L)
        var saved: List<String>? = null
        // Con el diálogo abierto, Robolectric no llega nunca a «quieto» (el reloj de fotogramas no
        // para): se avanza a mano.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PulsoTheme(themeMode = ThemeMode.LIGHT) {
                EditFeedDialog(
                    feed = orf,
                    categories = listOf("Austria", "Actualidad"),
                    onDismiss = {},
                    onSave = { title, _, category -> saved = listOf(title, category) },
                    onDelete = {}
                )
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val tree = compose.onAllNodes(isRoot()).printToString()
        assertTrue(tree, compose.onAllNodesWithText("Editar fuente").fetchSemanticsNodes().isNotEmpty())
        compose.onNode(hasText("Austria") and hasClickAction()).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Guardar").performClick()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(listOf("ORF.at News", "Austria"), saved)
    }
}
