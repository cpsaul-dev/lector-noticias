package dev.cpsaul.noticias.data.factcheck

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ArticleTimelineEntity
import dev.cpsaul.noticias.data.local.ArticleVariantEntity
import dev.cpsaul.noticias.data.local.ClaimReviewEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.LexicalEntryEntity
import dev.cpsaul.noticias.data.local.LexicalRequestCacheEntity
import dev.cpsaul.noticias.data.local.NewsDao
import dev.cpsaul.noticias.data.local.QuickActionCacheEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FactCheckHistoryCapTest {

    @Test
    fun openFeedSyncClient_storesUpTo200ItemsPerFeedAndRepositoryCapsTotal() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val itemsXml = (1..250).joinToString("\n") { i ->
                """
                <item>
                  <title>Verificación #$i sobre tema $i</title>
                  <link>${server.url("/item/$i")}</link>
                  <pubDate>Tue, 01 Dec 2026 10:00:00 +0000</pubDate>
                </item>
                """.trimIndent()
            }
            val rssXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"><channel><title>Maldita.es</title>$itemsXml</channel></rss>
            """.trimIndent()

            // 1 respuesta RSS + hasta 10 respuestas HTML (maxHtmlFetchesPerFeed = 10)
            server.enqueue(MockResponse.Builder().code(200).body(rssXml).build())
            repeat(10) {
                server.enqueue(MockResponse.Builder().code(200).body("<html><body><p>Sin JSON-LD</p></body></html>").build())
            }

            val client = OpenFactCheckFeedSyncClient(
                sources = listOf(OpenFactCheckSource("Maldita.es", server.url("/feed/").toString(), "es"))
            )
            val dao = FakeNewsDaoForCap()
            // Precargamos 700 entradas antiguas para comprobar el límite total de 800
            dao.upsertClaimReviews(
                (1..700).map { idx ->
                    ClaimReviewEntity(
                        id = "old-$idx",
                        claimText = "Antigua $idx",
                        ratingLabel = "Verificación publicada",
                        publisherName = "Newtral",
                        reviewUrl = "https://newtral.es/$idx",
                        sourceProvider = "Newtral",
                        publishedDate = "2026-01-01",
                        syncedAt = idx.toLong()
                    )
                }
            )

            val repo = FactCheckRepository(dao = dao, openFeedSyncClient = client)
            val syncedCount = repo.syncOpenFactCheckFeeds()

            assertEquals(200, syncedCount)
            assertTrue(dao.getClaimReviewCount() <= FactCheckRepository.MAX_TOTAL_CLAIM_REVIEWS)
            assertEquals(FactCheckRepository.MAX_TOTAL_CLAIM_REVIEWS, dao.getClaimReviewCount())
        } finally {
            server.close()
        }
    }
}

private class FakeNewsDaoForCap : NewsDao {
    private val claimsFlow = MutableStateFlow<List<ClaimReviewEntity>>(emptyList())

    override fun observeFeeds(): Flow<List<FeedEntity>> = MutableStateFlow(emptyList())
    override suspend fun getAllFeeds() = emptyList<FeedEntity>()
    override suspend fun upsertFeeds(feeds: List<FeedEntity>) {}
    override suspend fun upsertFeed(feed: FeedEntity) {}
    override suspend fun deleteFeed(feedId: String) {}
    override suspend fun updateFeedLastSynced(feedId: String, timestamp: Long) {}
    override suspend fun updateFeedDetails(feedId: String, title: String, url: String, category: String) {}
    override suspend fun updateFeedSyncState(
        feedId: String, lastSyncedAt: Long, etag: String?, lastModified: String?,
        consecutiveFailures: Int, backoffUntil: Long
    ) {}
    override suspend fun updateFeedUrlIfUnchanged(feedId: String, oldUrl: String, newUrl: String) {}
    override suspend fun fillFeedTitleIfBlank(feedId: String, title: String) {}
    override suspend fun renameCategory(oldName: String, newName: String) {}
    override suspend fun setFeedsCategory(feedIds: List<String>, category: String) {}
    override suspend fun deleteFeedsInCategory(category: String) {}
    override suspend fun getArticleOwners() = emptyList<dev.cpsaul.noticias.data.local.ArticleOwner>()
    override suspend fun insertNewArticles(articles: List<ArticleEntity>) {}
    override fun observeArticleList(): Flow<List<dev.cpsaul.noticias.data.local.ArticleListRow>> = MutableStateFlow(emptyList())
    override suspend fun updateArticleBody(articleId: String, body: String, isTruncated: Boolean) = Unit
    override suspend fun articleIdsWithText(fragment: String): List<String> = emptyList()
    override suspend fun getArticleBody(articleId: String): String? = null
    override fun observeArticles(): Flow<List<ArticleEntity>> = MutableStateFlow(emptyList())
    override fun observeBookmarkedArticles(): Flow<List<ArticleEntity>> = MutableStateFlow(emptyList())
    override fun observeArticlesByFeed(feedId: String): Flow<List<ArticleEntity>> = MutableStateFlow(emptyList())
    override fun observeTimelineArticles(timelineId: String): Flow<List<ArticleEntity>> = MutableStateFlow(emptyList())
    override fun searchArticles(query: String): Flow<List<ArticleEntity>> = MutableStateFlow(emptyList())
    override suspend fun getArticleById(articleId: String): ArticleEntity? = null
    override suspend fun getExistingArticleIds() = emptyList<String>()
    override suspend fun upsertArticles(articles: List<ArticleEntity>) {}
    override suspend fun setArticleRead(articleId: String, isRead: Boolean) {}
    override suspend fun setArticleBookmarked(articleId: String, isBookmarked: Boolean) {}
    override suspend fun countPurgeCandidates(olderThanMs: Long) = 0
    override suspend fun purgeOldUnreadArticles(olderThanMs: Long) = 0
    override suspend fun deleteArticleById(articleId: String) {}
    override suspend fun deleteUnsavedArticlesOfFeed(feedId: String) {}
    override suspend fun getAllArticlesOnce(): List<ArticleEntity> = emptyList()
    override suspend fun trimArticlesToNewest(keep: Int) = 0
    override suspend fun insertFeedIfMissing(feed: dev.cpsaul.noticias.data.local.FeedEntity) {}
    override suspend fun moveBookmarkedArticles(feedId: String, toFeedId: String, sourceName: String): Int = 0
    override suspend fun getRetentionRows(): List<dev.cpsaul.noticias.data.local.RetentionRow> = emptyList()
    override suspend fun deleteArticlesByIds(ids: List<String>): Int = 0
    override suspend fun capOversizedArticleText(maxTitle: Int, maxAuthor: Int, maxContent: Int, maxSummary: Int, maxUrl: Int) = 0
    override suspend fun getArticleRefsOfFeeds(feedIds: List<String>): List<dev.cpsaul.noticias.data.local.ArticleRef> =
        emptyList()
    override suspend fun updateArticleSummary(articleId: String, summary: String, summaryOrigin: String) {}
    override suspend fun updateArticleRewrittenTitle(articleId: String, rewrittenTitle: String) {}
    override suspend fun articlesWithoutImageUrl(limit: Int): List<ArticleEntity> = emptyList()
    override suspend fun setArticleImage(articleId: String, imageUrl: String, imageLocalPath: String?) {}
    override suspend fun imageUrlForLocalPath(imageLocalPath: String): String? = null
    override suspend fun updateArticleImagePathForUrl(imageUrl: String, imageLocalPath: String) {}
    override suspend fun updateArticleImageLocalPath(articleId: String, imageLocalPath: String?) {}
    override fun observeTimelines(): Flow<List<ArticleTimelineEntity>> = MutableStateFlow(emptyList())
    override suspend fun upsertTimeline(timeline: ArticleTimelineEntity) {}
    override suspend fun getQuickActionCache(articleId: String, actionType: String, inputHash: String): QuickActionCacheEntity? = null
    override suspend fun upsertQuickActionCache(entry: QuickActionCacheEntity) {}
    override suspend fun clearQuickActionCache() {}

    override fun observeClaimReviews(): Flow<List<ClaimReviewEntity>> = claimsFlow
    override suspend fun getAllClaimReviews(): List<ClaimReviewEntity> = claimsFlow.value
    override suspend fun getClaimReviewCount(): Int = claimsFlow.value.size
    override suspend fun upsertClaimReviews(entries: List<ClaimReviewEntity>) {
        val map = claimsFlow.value.associateBy { it.id }.toMutableMap()
        entries.forEach { map[it.id] = it }
        claimsFlow.value = map.values.toList()
    }
    override suspend fun deleteClaimReviewsByUrls(urls: List<String>) {}
    override suspend fun trimOldestClaimReviews(maxCount: Int) {
        claimsFlow.value = claimsFlow.value.sortedByDescending { it.syncedAt }.take(maxCount)
    }
    override suspend fun clearClaimReviews() { claimsFlow.value = emptyList() }

    override suspend fun getArticleVariant(
        articleId: String,
        sourceHash: String,
        targetLang: String,
        cefrLevel: String,
        versionType: String,
        promptVersion: String
    ): ArticleVariantEntity? = null
    override suspend fun upsertArticleVariant(variant: ArticleVariantEntity) {}
    override suspend fun clearArticleVariants() {}
    override suspend fun getLexicalRequestCache(requestKey: String): LexicalRequestCacheEntity? = null
    override suspend fun upsertLexicalRequestCache(entry: LexicalRequestCacheEntity) {}
    override suspend fun clearLexicalRequestCache() {}
    override suspend fun upsertLexicalEntry(entry: LexicalEntryEntity) {}
    override suspend fun getLexicalEntry(sourceLang: String, targetLang: String, lemma: String, senseKey: String): LexicalEntryEntity? = null
    override suspend fun clearLexicalEntries() {}
    override suspend fun searchArticleIdsFts(ftsQuery: String, limit: Int) = emptyList<String>()
}
