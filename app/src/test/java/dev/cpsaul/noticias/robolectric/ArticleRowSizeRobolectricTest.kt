package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.database.sqlite.SQLiteBlobTooBigException
import androidx.test.core.app.ApplicationProvider
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ArticleLimits
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import dev.cpsaul.noticias.diagnostics.ErrorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 1.13.4: la 1.13.2 se cerró al abrir con «Couldn't read row 166, col 0 from CursorWindow» en
 * `getAllArticlesOnce`: una fila de artículos no cabía en la ventana de 2 MB del cursor. Ahora
 * los textos tienen tope al guardar, las filas viejas se recortan en SQL sin leerlas, la
 * migración de Austria solo lee id y dirección, y la lista se recupera en vez de cerrar la app.
 */
@RunWith(RobolectricTestRunner::class)
class ArticleRowSizeRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: NewsDatabase
    private lateinit var repository: NewsRepository

    private object NoAi : AIHubConnector {
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
            AIResult.Success("", ExecutionTarget.DETERMINISTIC_FALLBACK)
    }

    /** Fila de más de 2 MB en cuanto a texto: título, cuerpo, resumen y foto `data:` enormes. */
    private val huge = RobolectricDb.article(
        id = "enorme",
        title = "T".repeat(1_200_000),
        body = "Cuerpo ".repeat(300_000),
        summary = "R".repeat(600_000)
    ).copy(
        author = "A".repeat(10_000),
        imageUrl = "data:image/png;base64," + "Q".repeat(500_000),
        url = "https://example.org/" + "x".repeat(10_000)
    )
    private val normal = RobolectricDb.article(id = "normal", title = "Wien baut", body = "Die Stadt baut 12 Kilometer.")

    @Before
    fun setUp() = runBlocking {
        db = RobolectricDb.inMemory()
        db.newsDao().upsertFeed(RobolectricDb.feed())
        val cache = ImageDiskCache(File(context.cacheDir, "img-row-size"))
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
        ErrorLog.clearReports(context)
    }

    @Test
    fun lasFilasEnormesSeRecortanEnSqlSinLeerlasYLaTablaSeLeeEntera() = runBlocking {
        val dao = db.newsDao()
        // Se escribe tal cual, como lo dejaron versiones anteriores (sin tope).
        dao.upsertArticles(listOf(huge, normal))

        assertEquals(1, ArticleLimits.capStoredRows(dao))

        val rows = dao.getAllArticlesOnce().associateBy { it.id }
        val fixed = rows.getValue("enorme")
        assertEquals(ArticleLimits.MAX_TITLE, fixed.title.length)
        assertEquals(ArticleLimits.MAX_CONTENT, fixed.contentMarkdown.length)
        assertEquals(ArticleLimits.MAX_SUMMARY, fixed.summary!!.length)
        assertEquals(ArticleLimits.MAX_AUTHOR, fixed.author!!.length)
        assertEquals(ArticleLimits.MAX_URL, fixed.url.length)
        assertNull("una foto data: no se guarda", fixed.imageUrl)
        assertEquals(normal, rows.getValue("normal"))
        // Ya no queda nada que recortar.
        assertEquals(0, ArticleLimits.capStoredRows(dao))
    }

    @Test
    fun alGuardarCadaTextoEntraEnSuTope() {
        val capped = ArticleLimits.capped(huge)
        assertEquals(ArticleLimits.MAX_TITLE, capped.title.length)
        assertEquals(ArticleLimits.MAX_CONTENT, capped.contentMarkdown.length)
        assertEquals(ArticleLimits.MAX_SUMMARY, capped.summary!!.length)
        assertNull(capped.imageUrl)
        // Un artículo normal no se toca (ni se copia).
        assertTrue(ArticleLimits.capped(normal) === normal)
    }

    @Test
    fun laListaDeArticulosSeLeeAunqueHayaUnaFilaEnorme() = runBlocking {
        db.newsDao().upsertArticles(listOf(huge, normal))
        // Recorta al abrir (trimStorage) antes de la carga de la lista, como en la app.
        repository.trimStorage()
        val ids = repository.observeArticles().first().map { it.id }.toSet()
        assertEquals(setOf("enorme", "normal"), ids)
    }

    @Test
    fun laMigracionDeAustriaSoloLeeIdYDireccionYNoBorraGuardados() = runBlocking {
        val dao = db.newsDao()
        val austria = FeedEntity(
            id = "at-feed", title = "Lokal", url = "https://lokalzeitung.example.at/rss.xml", category = "Austria", lastSyncedAt = 0L
        )
        // Una fuente que no cambia de sección: las que cambian se vacían enteras (sin guardados).
        dao.upsertFeed(austria)
        dao.upsertArticles(
            listOf(
                huge.copy(id = "deporte", feedId = "at-feed", url = "https://kurier.at/sport/fussball/rapid/1"),
                RobolectricDb.article(id = "deporte-guardado", title = "Tor", body = "Tor", feedId = "at-feed", bookmarked = true)
                    .copy(url = "https://kurier.at/sport/fussball/austria/2"),
                RobolectricDb.article(id = "politica", title = "Budget", body = "Budget", feedId = "at-feed")
                    .copy(url = "https://kurier.at/politik/inland/budget/3"),
                normal
            )
        )

        repository.migrateAustrianFeeds(listOf(austria))

        val left = dao.getArticleRefsOfFeeds(listOf("at-feed", "feed-1")).map { it.id }.toSet()
        assertEquals(setOf("deporte-guardado", "politica", "normal"), left)
    }

    @Test
    fun soloLosFallosDeCursorSeRecuperan() {
        assertTrue(
            ArticleLimits.isCursorReadFailure(
                IllegalStateException("Couldn't read row 166, col 0 from CursorWindow.  Make sure the Cursor is initialized")
            )
        )
        assertTrue(ArticleLimits.isCursorReadFailure(SQLiteBlobTooBigException("Row too big to fit into CursorWindow")))
        assertFalse(ArticleLimits.isCursorReadFailure(IllegalStateException("otra cosa")))
        assertFalse(ArticleLimits.isCursorReadFailure(CancellationException("Job was cancelled")))
    }

    @Test
    fun unaCancelacionNoVaAlInformeDeErrores() {
        ErrorLog.isEnabled = true
        ErrorLog.clearReports(context)

        ErrorLog.record(context, "Sincronización periódica", CancellationException("Job was cancelled"))
        assertEquals(0, ErrorLog.reportCount(context))

        ErrorLog.record(context, "Sincronización periódica", IllegalStateException("fallo de verdad"))
        assertEquals(1, ErrorLog.reportCount(context))
    }
}
