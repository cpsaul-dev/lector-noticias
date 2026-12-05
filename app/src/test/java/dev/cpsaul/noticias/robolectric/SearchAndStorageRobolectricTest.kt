package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.domain.engine.ArticleSearch
import dev.cpsaul.noticias.ui.viewmodel.NewsUiState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Búsqueda (índice FTS real de Room) y límites de almacenamiento, con SQLite de verdad. */
@RunWith(AndroidJUnit4::class)
class SearchAndStorageRobolectricTest {

    private lateinit var db: NewsDatabase

    private val austria = RobolectricDb.article(
        id = "at",
        title = "Österreich erhöht die Pensionen",
        body = "Die Regierung in Wien hat die Erhöhung beschlossen.",
        publishedAt = 3_000L
    )
    private val energy = RobolectricDb.article(
        id = "es",
        title = "La energía solar bate récords",
        body = "La generación renovable llegó al 62 % en el trimestre.",
        publishedAt = 2_000L
    )
    private val street = RobolectricDb.article(
        id = "st",
        title = "Neue Radwege in der Hauptstraße",
        body = "Die Stadt baut 12 Kilometer.",
        publishedAt = 1_000L
    )

    @Before
    fun setUp() = runBlocking {
        db = RobolectricDb.inMemory()
        db.newsDao().upsertFeed(RobolectricDb.feed())
        db.newsDao().upsertArticles(listOf(austria, energy, street))
    }

    @After
    fun tearDown() = db.close()

    /** Lo que ve el usuario en Buscar: índice FTS + comparación en memoria, como en la app. */
    private fun search(query: String): List<String> = runBlocking {
        val fts = ArticleSearch.ftsQuery(query)?.let { db.newsDao().searchArticleIdsFts(it).toSet() }
        NewsUiState(articles = listOf(austria, energy, street), searchQuery = query, ftsMatchedIds = fts)
            .articlesMatchingSearch()
            .map { it.id }
    }

    @Test
    fun ftsFindsWordsInTheBody() {
        assertEquals(listOf("es"), search("renovable"))
        assertEquals(listOf("at"), search("Wien"))
    }

    @Test
    fun searchIgnoresCaseOfAccentedInitials() {
        // El índice FTS4 «simple» no pasa «Ö» a minúscula: antes esta búsqueda no daba nada.
        assertEquals(listOf("at"), search("österreich"))
        assertEquals(listOf("at"), search("ÖSTERREICH"))
    }

    @Test
    fun searchIgnoresAccentsAndSharpS() {
        assertEquals(listOf("es"), search("energia"))
        assertEquals(listOf("st"), search("hauptstrasse"))
    }

    @Test
    fun searchWhileIndexIsPendingStillFindsBody() {
        val ids = NewsUiState(articles = listOf(austria, energy, street), searchQuery = "kilometer", ftsMatchedIds = null)
            .articlesMatchingSearch().map { it.id }
        assertEquals(listOf("st"), ids)
    }

    @Test
    fun updatingAFeedKeepsItsArticles() = runBlocking {
        // Con REPLACE el borrado en cascada se llevaría los artículos de la fuente al sincronizar.
        db.newsDao().upsertFeed(RobolectricDb.feed().copy(lastSyncedAt = 99L))
        assertEquals(3, db.newsDao().getExistingArticleIds().size)
    }

    @Test
    fun trimKeepsNewestAndEveryBookmark() = runBlocking {
        val old = RobolectricDb.article(id = "old", title = "Alt", body = "Alt.", publishedAt = 10L, bookmarked = true)
        db.newsDao().upsertArticles(listOf(old))
        db.newsDao().trimArticlesToNewest(keep = 1)
        val ids = db.newsDao().getExistingArticleIds().toSet()
        assertEquals(setOf("at", "old"), ids)
        // El índice sigue al día tras borrar: lo recortado ya no aparece al buscar.
        assertTrue(db.newsDao().searchArticleIdsFts("trimestre*").isEmpty())
    }
}
