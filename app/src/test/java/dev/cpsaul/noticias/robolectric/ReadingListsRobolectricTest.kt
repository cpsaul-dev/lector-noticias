package dev.cpsaul.noticias.robolectric

import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.local.ReadingListEntity
import dev.cpsaul.noticias.data.local.ReadingListItemEntity
import dev.cpsaul.noticias.data.local.ReadingLists
import dev.cpsaul.noticias.data.local.SavedArchiveFeed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Listas de lectura (1.16.0) con Room de verdad: un artículo en una lista no se recorta ni se pierde. */
@RunWith(RobolectricTestRunner::class)
class ReadingListsRobolectricTest {

    private lateinit var db: NewsDatabase

    @Before
    fun setUp() = runBlocking {
        db = RobolectricDb.inMemory()
        val news = db.newsDao()
        news.upsertFeed(RobolectricDb.feed())
        news.insertNewArticles(
            (1..5).map { RobolectricDb.article("a$it", "Titular $it", "Cuerpo $it", publishedAt = it * 1_000L) }
        )
        db.readingListDao().insertReadingList(ReadingLists.readLater())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun leerLuegoVaPrimeroYNoSeBorra() = runBlocking {
        val dao = db.readingListDao()
        dao.insertReadingList(ReadingListEntity("lista-1", "Elecciones", 5L))
        dao.deleteReadingList(ReadingLists.READ_LATER)
        val lists = dao.observeReadingLists().first()
        assertEquals(listOf(ReadingLists.READ_LATER, "lista-1"), lists.map { it.id })
    }

    @Test
    fun articuloEnUnaLista_noSeRecortaNiSePurga() = runBlocking {
        db.readingListDao().addReadingListItem(ReadingListItemEntity(ReadingLists.READ_LATER, "a1", 10L))
        val news = db.newsDao()
        assertFalse(news.getRetentionRows().any { it.id == "a1" })
        news.trimArticlesToNewest(1)
        news.purgeOldUnreadArticles(Long.MAX_VALUE)
        val ids = news.getExistingArticleIds().toSet()
        assertTrue("a1" in ids)
        assertFalse("a2" in ids)
    }

    @Test
    fun borrarLaFuente_guardaLosDeLasListasEnElArchivo() = runBlocking {
        db.readingListDao().addReadingListItem(ReadingListItemEntity(ReadingLists.READ_LATER, "a2", 10L))
        val news = db.newsDao()
        news.insertFeedIfMissing(SavedArchiveFeed.entity())
        news.moveBookmarkedArticles("feed-1", SavedArchiveFeed.ID, "Der Standard")
        news.deleteFeed("feed-1")
        val left = db.readingListDao().getReadingListArticles(ReadingLists.READ_LATER)
        assertEquals(listOf("a2"), left.map { it.id })
        assertEquals(SavedArchiveFeed.ID, left.single().feedId)
    }

    @Test
    fun borrarLaListaNoBorraLosArticulosYBorrarElArticuloLoQuitaDeLaLista() = runBlocking {
        val dao = db.readingListDao()
        dao.insertReadingList(ReadingListEntity("lista-1", "Clima", 5L))
        dao.addReadingListItem(ReadingListItemEntity("lista-1", "a3", 10L))
        dao.addReadingListItem(ReadingListItemEntity(ReadingLists.READ_LATER, "a4", 10L))
        dao.deleteReadingList("lista-1")
        assertTrue("a3" in db.newsDao().getExistingArticleIds())
        db.newsDao().deleteArticleById("a4")
        assertTrue(dao.getReadingListArticles(ReadingLists.READ_LATER).isEmpty())
    }
}
