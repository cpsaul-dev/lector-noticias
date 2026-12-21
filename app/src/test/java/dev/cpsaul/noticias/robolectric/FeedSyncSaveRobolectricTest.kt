package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.data.local.ArticleImageUpdate
import dev.cpsaul.noticias.data.local.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 1.33.0: lo que deja cada fuente al sincronizar va en una transacción, con SQLite de verdad. */
@RunWith(AndroidJUnit4::class)
class FeedSyncSaveRobolectricTest {
    private lateinit var db: NewsDatabase

    @Before
    fun setUp() {
        db = RobolectricDb.inMemory()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun saveFeedSyncWritesStateUrlTitleAndNewArticles() = runBlocking {
        val dao = db.newsDao()
        val original = RobolectricDb.feed().copy(title = "")
        dao.upsertFeed(original)
        val synced = original.copy(
            title = "Der Standard",
            url = "https://example.org/moved.xml",
            lastSyncedAt = 42L,
            etag = "e1"
        )
        dao.saveFeedSync(
            state = synced,
            originalUrl = original.url,
            fillTitle = true,
            newArticles = listOf(RobolectricDb.article("n1", "Neu", "Text"))
        )

        val stored = dao.getAllFeeds().single()
        assertEquals(42L, stored.lastSyncedAt)
        assertEquals("e1", stored.etag)
        assertEquals("https://example.org/moved.xml", stored.url)
        assertEquals("Der Standard", stored.title)
        assertEquals(listOf("n1"), dao.getExistingArticleIds())
    }

    @Test
    fun aKnownArticleKeepsItsReadState() = runBlocking {
        val dao = db.newsDao()
        val feed = RobolectricDb.feed()
        dao.upsertFeed(feed)
        dao.insertNewArticles(listOf(RobolectricDb.article("a", "Alt", "Text").copy(isRead = true)))
        dao.saveFeedSync(feed, feed.url, fillTitle = false, newArticles = listOf(RobolectricDb.article("a", "Alt", "Text")))
        assertEquals(true, dao.getArticleById("a")!!.isRead)
    }

    @Test
    fun setArticleImagesWritesAllInOneGo() = runBlocking {
        val dao = db.newsDao()
        dao.upsertFeed(RobolectricDb.feed())
        dao.insertNewArticles(listOf(RobolectricDb.article("a", "A", "x"), RobolectricDb.article("b", "B", "y")))
        dao.setArticleImages(
            listOf(
                ArticleImageUpdate("a", "https://img/a.jpg", "/cache/a"),
                ArticleImageUpdate("b", "", null)
            )
        )
        val byId = dao.getAllArticlesOnce().associateBy { it.id }
        assertEquals("https://img/a.jpg", byId.getValue("a").imageUrl)
        assertEquals("/cache/a", byId.getValue("a").imageLocalPath)
        assertEquals("", byId.getValue("b").imageUrl)
    }
}
