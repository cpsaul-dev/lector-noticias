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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FactCheckRemoveSeedTest {

    @Test
    fun seedAssetFile_containsZeroInventedClaims() {
        val candidates = listOf(
            File("src/main/assets/factcheck/claim_review_seed.json"),
            File("app/src/main/assets/factcheck/claim_review_seed.json")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("No se encontró claim_review_seed.json")
        val parsed = ClaimReviewJsonLdParser.parse(file.readText(), sourceProvider = "ClaimReview / Data Commons")
        assertTrue("claim_review_seed.json debe estar vacío", parsed.isEmpty())
    }

    @Test
    fun purgeLegacySeedClaims_deletesOnlyInventedSeedUrlsAndKeepsRealClaims() = runBlocking {
        val dao = FakeNewsDaoForSeed()
        val legacy = FactCheckRepository.LEGACY_SEED_URLS.mapIndexed { idx, url ->
            ClaimReviewEntity(
                id = "seed-$idx",
                claimText = "Ejemplo inventado $idx",
                ratingLabel = "Falso",
                publisherName = "Full Fact",
                reviewUrl = url,
                sourceProvider = "ClaimReview / Data Commons",
                publishedDate = "2026-01-01",
                syncedAt = 1_000L
            )
        }
        val real = ClaimReviewEntity(
            id = "real-1",
            claimText = "Verificación real de Maldita",
            ratingLabel = "Verificación publicada",
            publisherName = "Maldita.es",
            reviewUrl = "https://maldita.es/malditobulo/2026/real-check/",
            sourceProvider = "Maldita.es",
            publishedDate = "2026-11-01",
            syncedAt = 2_000L
        )
        dao.upsertClaimReviews(legacy + real)

        val repo = FactCheckRepository(dao)
        repo.purgeLegacySeedClaims()

        val remaining = dao.getAllClaimReviews()
        assertEquals(listOf("real-1"), remaining.map { it.id })
    }
}

private class FakeNewsDaoForSeed : NewsDao {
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
    override suspend fun deleteClaimReviewsByUrls(urls: List<String>) {
        val set = urls.toSet()
        claimsFlow.value = claimsFlow.value.filterNot { it.reviewUrl in set }
    }
    override suspend fun trimOldestClaimReviews(maxCount: Int) {}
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
