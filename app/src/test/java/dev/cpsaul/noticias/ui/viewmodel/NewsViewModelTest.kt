package dev.cpsaul.noticias.ui.viewmodel

import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ArticleTimelineEntity
import dev.cpsaul.noticias.data.local.ArticleVariantEntity
import dev.cpsaul.noticias.data.local.ClaimReviewEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.LexicalEntryEntity
import dev.cpsaul.noticias.data.local.LexicalRequestCacheEntity
import dev.cpsaul.noticias.data.local.NewsDao
import dev.cpsaul.noticias.data.local.QuickActionCacheEntity
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.repository.NewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * Tests unitarios para los flujos de lectura, borrado, búsqueda y cancelación de tareas de IA
 * usando fakes de [NewsDao] y [AIHubConnector] con [NewsRepository] y [NewsUiState].
 *
 * NOTA DE TESTABILIDAD (sin refactorizar, según instrucciones):
 * [NewsViewModel] hereda de `AndroidViewModel(application)` e instancia directamente en su cuerpo
 * `AppPreferences(appContext)`, `NewsDatabase.getInstance(appContext)`, `LearningDatabase.getInstance(appContext)`,
 * `AndroidKeystoreChatGptSessionStore(appContext)`, `DefaultAiHubConnector.create(appContext)`,
 * `NewsRepository(...)`, `LearningRepository(...)` y `LearningAudioController(appContext)` sin inyección
 * por constructor ni factory. Por ello, no es posible instanciar `NewsViewModel` directamente en tests JVM
 * puros con repositorios fake sin refactorizar su constructor. Estos tests cubren la lógica subyacente
 * en [NewsRepository] (con [FakeNewsDao] y [FakeAIHubConnector]) y las funciones puras de filtrado/búsqueda
 * de [NewsUiState].
 */
class NewsViewModelTest {

    private fun sampleFeed(id: String = "feed-1", category: String = "Tecnología") = FeedEntity(
        id = id,
        title = "Fuente $id",
        url = "https://example.com/$id.xml",
        category = category,
        lastSyncedAt = 1_000L
    )

    private fun sampleArticle(
        id: String,
        feedId: String = "feed-1",
        title: String = "Titular $id",
        content: String = "Cuerpo del artículo $id",
        summary: String? = null,
        isRead: Boolean = false,
        publishedAt: Long = 1_000L
    ) = ArticleEntity(
        id = id,
        feedId = feedId,
        title = title,
        contentMarkdown = content,
        summary = summary,
        url = "https://example.com/$id",
        publishedAt = publishedAt,
        isRead = isRead
    )

    private fun createRepository(
        dao: FakeNewsDao = FakeNewsDao(),
        aiConnector: AIHubConnector = FakeAIHubConnector()
    ): NewsRepository {
        val tempDir = Files.createTempDirectory("pulso-vm-test").toFile().apply { deleteOnExit() }
        val imageCache = ImageDiskCache(tempDir)
        return NewsRepository(
            dao = dao,
            fetcher = FeedNetworkFetcher(imageDiskCache = imageCache),
            imageDiskCache = imageCache,
            factCheckRepository = FactCheckRepository(dao),
            aiConnector = aiConnector
        )
    }

    @Test
    fun markRead_updatesArticleReadFlagInRepository() = runBlocking {
        val dao = FakeNewsDao(
            initialArticles = listOf(
                sampleArticle("a1", isRead = false),
                sampleArticle("a2", isRead = true)
            )
        )
        val repo = createRepository(dao)

        repo.markRead("a1", isRead = true)
        val afterMark = repo.observeArticles().first()
        assertTrue(afterMark.first { it.id == "a1" }.isRead)
        assertTrue(afterMark.first { it.id == "a2" }.isRead)

        repo.markRead("a2", isRead = false)
        val afterToggle = repo.observeArticles().first()
        assertFalse(afterToggle.first { it.id == "a2" }.isRead)
    }

    @Test
    fun deleteArticle_removesArticleFromRepository() = runBlocking {
        val dao = FakeNewsDao(
            initialArticles = listOf(
                sampleArticle("a1"),
                sampleArticle("a2")
            )
        )
        val repo = createRepository(dao)

        repo.deleteArticle("a1")
        val remaining = repo.observeArticles().first()
        assertEquals(listOf("a2"), remaining.map { it.id })
    }

    @Test
    fun search_filtersBySubstringAndRespectsFtsIdsAndCategory() {
        val techFeed = sampleFeed("f-tech", category = "Tecnología")
        val scienceFeed = sampleFeed("f-sci", category = "Ciencia")
        val a1 = sampleArticle("a1", feedId = "f-tech", title = "Avance en Kotlin Multiplatform", content = "Notas técnicas")
        val a2 = sampleArticle("a2", feedId = "f-sci", title = "Descubrimiento espacial", content = "Uso de Kotlin en telemetría")
        val a3 = sampleArticle("a3", feedId = "f-tech", title = "Resumen semanal", summary = "Incluye Kotlin 2.0", content = "Otro texto")
        val a4 = sampleArticle("a4", feedId = "f-sci", title = "Clima oceánico", content = "Sin relación")

        val baseState = NewsUiState(
            feeds = listOf(techFeed, scienceFeed),
            articles = listOf(a1, a2, a3, a4)
        )

        // 1. Substring fallback when ftsMatchedIds == null
        val substringMatches = baseState.copy(searchQuery = "kotlin").articlesMatchingSearch()
        assertEquals(listOf("a1", "a2", "a3"), substringMatches.map { it.id })

        // 2. Category + searchQuery in filteredArticles()
        val techOnly = baseState.copy(
            searchQuery = "kotlin",
            selectedCategory = "Tecnología"
        ).filteredArticles()
        assertEquals(listOf("a1", "a3"), techOnly.map { it.id })

        // 3. With FTS ids, the body comes from the index and title/summary are matched in memory
        //    (the FTS4 "simple" index misses non-ASCII capitals such as «Ö»).
        val ftsFiltered = baseState.copy(
            searchQuery = "kotlin",
            ftsMatchedIds = setOf("a2")
        ).articlesMatchingSearch()
        assertEquals(listOf("a1", "a2", "a3"), ftsFiltered.map { it.id })
        val bodyOnly = baseState.copy(
            searchQuery = "telemetría",
            ftsMatchedIds = emptySet()
        ).articlesMatchingSearch()
        assertEquals("body matches only through the index", emptyList<String>(), bodyOnly.map { it.id })

        // 4. Blank query returns all articles
        assertEquals(4, baseState.copy(searchQuery = "   ").articlesMatchingSearch().size)
    }

    @Test
    fun cancelAiJob_cancelsInFlightSummarizeWithoutPersistingSummary() = runBlocking {
        val dao = FakeNewsDao(initialArticles = listOf(sampleArticle("a1", summary = null)))
        val started = CompletableDeferred<Unit>()
        val neverCompletes = CompletableDeferred<AIResult<String>>()
        val fakeAi = FakeAIHubConnector(
            onExecute = {
                started.complete(Unit)
                neverCompletes.await()
            }
        )
        val repo = createRepository(dao, fakeAi)
        val article = dao.getArticleById("a1")!!

        var caughtCancellation = false
        val job = launch {
            try {
                repo.summarizeArticle(article)
            } catch (e: CancellationException) {
                caughtCancellation = true
                throw e
            }
        }

        started.await()
        job.cancel()
        job.join()

        assertTrue("El Job de IA debe quedar cancelado", job.isCancelled)
        assertTrue("Debe propagar CancellationException al cancelar", caughtCancellation)
        assertNull(
            "No debe persistirse ningún resumen tras cancelar el trabajo de IA",
            dao.getArticleById("a1")?.summary
        )
    }
}

private class FakeAIHubConnector(
    private val onExecute: suspend (AITaskType) -> AIResult<String> = {
        AIResult.Success("Resumen fake", ExecutionTarget.LOCAL_ONNX_GEMMA)
    }
) : AIHubConnector {
    override suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> = onExecute(task)
}

private class FakeNewsDao(
    initialFeeds: List<FeedEntity> = emptyList(),
    initialArticles: List<ArticleEntity> = emptyList()
) : NewsDao {
    private val feedsFlow = MutableStateFlow(initialFeeds)
    private val articlesFlow = MutableStateFlow(initialArticles)
    private val timelinesFlow = MutableStateFlow<List<ArticleTimelineEntity>>(emptyList())
    private val quickCache = mutableMapOf<String, QuickActionCacheEntity>()
    private val claimReviewsFlow = MutableStateFlow<List<ClaimReviewEntity>>(emptyList())
    private val variants = mutableListOf<ArticleVariantEntity>()
    private val lexicalCache = mutableMapOf<String, LexicalRequestCacheEntity>()
    private val lexicalEntries = mutableListOf<LexicalEntryEntity>()

    override fun observeFeeds(): Flow<List<FeedEntity>> = feedsFlow
    override suspend fun getAllFeeds(): List<FeedEntity> = feedsFlow.value
    override suspend fun upsertFeeds(feeds: List<FeedEntity>) {
        val map = feedsFlow.value.associateBy { it.id }.toMutableMap()
        feeds.forEach { map[it.id] = it }
        feedsFlow.value = map.values.toList()
    }
    override suspend fun upsertFeed(feed: FeedEntity) = upsertFeeds(listOf(feed))
    override suspend fun deleteFeed(feedId: String) {
        feedsFlow.value = feedsFlow.value.filterNot { it.id == feedId }
    }
    override suspend fun updateFeedLastSynced(feedId: String, timestamp: Long) {
        feedsFlow.value = feedsFlow.value.map {
            if (it.id == feedId) it.copy(lastSyncedAt = timestamp) else it
        }
    }

    private fun editFeeds(predicate: (FeedEntity) -> Boolean, change: (FeedEntity) -> FeedEntity) {
        feedsFlow.value = feedsFlow.value.map { if (predicate(it)) change(it) else it }
    }
    override suspend fun updateFeedDetails(feedId: String, title: String, url: String, category: String) =
        editFeeds({ it.id == feedId }) { it.copy(title = title, url = url, category = category) }
    override suspend fun updateFeedSyncState(
        feedId: String, lastSyncedAt: Long, etag: String?, lastModified: String?,
        consecutiveFailures: Int, backoffUntil: Long
    ) = editFeeds({ it.id == feedId }) {
        it.copy(
            lastSyncedAt = lastSyncedAt, etag = etag, lastModified = lastModified,
            consecutiveFailures = consecutiveFailures, backoffUntil = backoffUntil
        )
    }
    override suspend fun updateFeedUrlIfUnchanged(feedId: String, oldUrl: String, newUrl: String) =
        editFeeds({ it.id == feedId && it.url == oldUrl }) { it.copy(url = newUrl) }
    override suspend fun fillFeedTitleIfBlank(feedId: String, title: String) =
        editFeeds({ it.id == feedId && it.title.isEmpty() }) { it.copy(title = title) }
    override suspend fun renameCategory(oldName: String, newName: String) =
        editFeeds({ it.category == oldName }) { it.copy(category = newName) }
    override suspend fun setFeedsCategory(feedIds: List<String>, category: String) =
        editFeeds({ it.id in feedIds }) { it.copy(category = category) }
    override suspend fun deleteFeedsInCategory(category: String) {
        val gone = feedsFlow.value.filter { it.category == category }.map { it.id }.toSet()
        feedsFlow.value = feedsFlow.value.filterNot { it.id in gone }
        articlesFlow.value = articlesFlow.value.filterNot { it.feedId in gone }
    }
    override suspend fun getArticleOwners() =
        articlesFlow.value.map { dev.cpsaul.noticias.data.local.ArticleOwner(it.id, it.feedId) }
    override suspend fun insertNewArticles(articles: List<ArticleEntity>) {
        val map = articlesFlow.value.associateBy { it.id }.toMutableMap()
        articles.forEach { map.putIfAbsent(it.id, it) }
        articlesFlow.value = map.values.toList()
    }

    override fun observeArticleList(): Flow<List<dev.cpsaul.noticias.data.local.ArticleListRow>> =
        articlesFlow.map { list ->
            list.map { a ->
                dev.cpsaul.noticias.data.local.ArticleListRow(
                    a.copy(contentMarkdown = a.contentMarkdown.take(dev.cpsaul.noticias.data.local.ArticleBodies.LIST_CHARS)),
                    a.contentMarkdown.length
                )
            }
        }
    override suspend fun updateArticleBody(articleId: String, body: String, isTruncated: Boolean) = Unit
    override suspend fun articleIdsWithText(fragment: String): List<String> = emptyList()
    override suspend fun getArticleBody(articleId: String): String? =
        articlesFlow.value.firstOrNull { it.id == articleId }?.contentMarkdown
    override fun observeArticles(): Flow<List<ArticleEntity>> = articlesFlow
    override fun observeBookmarkedArticles(): Flow<List<ArticleEntity>> =
        articlesFlow.map { list -> list.filter { it.isBookmarked } }
    override fun observeArticlesByFeed(feedId: String): Flow<List<ArticleEntity>> =
        articlesFlow.map { list -> list.filter { it.feedId == feedId } }
    override fun observeTimelineArticles(timelineId: String): Flow<List<ArticleEntity>> =
        articlesFlow.map { list -> list.filter { it.timelineId == timelineId } }
    override fun searchArticles(query: String): Flow<List<ArticleEntity>> =
        articlesFlow.map { list ->
            val q = query.lowercase()
            list.filter {
                it.title.lowercase().contains(q) ||
                    it.contentMarkdown.lowercase().contains(q) ||
                    (it.summary?.lowercase()?.contains(q) == true)
            }
        }
    override suspend fun getArticleById(articleId: String): ArticleEntity? =
        articlesFlow.value.firstOrNull { it.id == articleId }
    override suspend fun getExistingArticleIds(): List<String> =
        articlesFlow.value.map { it.id }
    override suspend fun upsertArticles(articles: List<ArticleEntity>) {
        val map = articlesFlow.value.associateBy { it.id }.toMutableMap()
        articles.forEach { map[it.id] = it }
        articlesFlow.value = map.values.toList()
    }
    override suspend fun setArticleRead(articleId: String, isRead: Boolean) {
        articlesFlow.value = articlesFlow.value.map {
            if (it.id == articleId) it.copy(isRead = isRead) else it
        }
    }
    override suspend fun setArticleBookmarked(articleId: String, isBookmarked: Boolean) {
        articlesFlow.value = articlesFlow.value.map {
            if (it.id == articleId) it.copy(isBookmarked = isBookmarked) else it
        }
    }
    override suspend fun countPurgeCandidates(olderThanMs: Long): Int =
        articlesFlow.value.count { !it.isBookmarked && !it.isRead && it.publishedAt < olderThanMs }
    override suspend fun purgeOldUnreadArticles(olderThanMs: Long): Int {
        val before = articlesFlow.value.size
        articlesFlow.value = articlesFlow.value.filterNot {
            !it.isBookmarked && !it.isRead && it.publishedAt < olderThanMs
        }
        return before - articlesFlow.value.size
    }
    override suspend fun deleteArticleById(articleId: String) {
        articlesFlow.value = articlesFlow.value.filterNot { it.id == articleId }
    }
    override suspend fun deleteUnsavedArticlesOfFeed(feedId: String) {
        articlesFlow.value = articlesFlow.value.filterNot { it.feedId == feedId && !it.isBookmarked }
    }
    override suspend fun getAllArticlesOnce(): List<ArticleEntity> = articlesFlow.value
    override suspend fun trimArticlesToNewest(keep: Int): Int = 0
    override suspend fun insertFeedIfMissing(feed: dev.cpsaul.noticias.data.local.FeedEntity) {}
    override suspend fun moveBookmarkedArticles(feedId: String, toFeedId: String, sourceName: String): Int = 0
    override suspend fun getRetentionRows(): List<dev.cpsaul.noticias.data.local.RetentionRow> = emptyList()
    override suspend fun deleteArticlesByIds(ids: List<String>): Int = 0
    override suspend fun capOversizedArticleText(maxTitle: Int, maxAuthor: Int, maxContent: Int, maxSummary: Int, maxUrl: Int): Int = 0
    override suspend fun getArticleRefsOfFeeds(feedIds: List<String>): List<dev.cpsaul.noticias.data.local.ArticleRef> =
        articlesFlow.value.filter { it.feedId in feedIds }.map { dev.cpsaul.noticias.data.local.ArticleRef(it.id, it.feedId, it.url, it.isBookmarked) }
    override suspend fun updateArticleSummary(articleId: String, summary: String, summaryOrigin: String) {
        articlesFlow.value = articlesFlow.value.map {
            if (it.id == articleId) it.copy(summary = summary, summaryOrigin = summaryOrigin) else it
        }
    }
    override suspend fun updateArticleRewrittenTitle(articleId: String, rewrittenTitle: String) {
        articlesFlow.value = articlesFlow.value.map {
            if (it.id == articleId) it.copy(rewrittenTitle = rewrittenTitle) else it
        }
    }
    override suspend fun articlesWithoutImageUrl(limit: Int): List<ArticleEntity> = emptyList()
    override suspend fun setArticleImage(articleId: String, imageUrl: String, imageLocalPath: String?) {}
    override suspend fun imageUrlForLocalPath(imageLocalPath: String): String? = null
    override suspend fun updateArticleImagePathForUrl(imageUrl: String, imageLocalPath: String) {}
    override suspend fun updateArticleImageLocalPath(articleId: String, imageLocalPath: String?) {
        articlesFlow.value = articlesFlow.value.map {
            if (it.id == articleId) it.copy(imageLocalPath = imageLocalPath) else it
        }
    }

    override fun observeTimelines(): Flow<List<ArticleTimelineEntity>> = timelinesFlow
    override suspend fun upsertTimeline(timeline: ArticleTimelineEntity) {
        timelinesFlow.value = timelinesFlow.value.filterNot { it.id == timeline.id } + timeline
    }

    override suspend fun getQuickActionCache(
        articleId: String,
        actionType: String,
        inputHash: String
    ): QuickActionCacheEntity? = quickCache["$articleId-$actionType-$inputHash"]

    override suspend fun upsertQuickActionCache(entry: QuickActionCacheEntity) {
        quickCache["${entry.articleId}-${entry.actionType}-${entry.inputHash}"] = entry
    }

    override suspend fun clearQuickActionCache() {
        quickCache.clear()
    }

    override fun observeClaimReviews(): Flow<List<ClaimReviewEntity>> = claimReviewsFlow
    override suspend fun getAllClaimReviews(): List<ClaimReviewEntity> = claimReviewsFlow.value
    override suspend fun getClaimReviewCount(): Int = claimReviewsFlow.value.size
    override suspend fun upsertClaimReviews(entries: List<ClaimReviewEntity>) {
        claimReviewsFlow.value = entries
    }
    override suspend fun deleteClaimReviewsByUrls(urls: List<String>) {}
    override suspend fun trimOldestClaimReviews(maxCount: Int) {}
    override suspend fun clearClaimReviews() {
        claimReviewsFlow.value = emptyList()
    }

    override suspend fun getArticleVariant(
        articleId: String,
        sourceHash: String,
        targetLang: String,
        cefrLevel: String,
        versionType: String,
        promptVersion: String
    ): ArticleVariantEntity? = variants.lastOrNull {
        it.articleId == articleId &&
            it.sourceHash == sourceHash &&
            it.targetLang == targetLang &&
            it.cefrLevel == cefrLevel &&
            it.versionType == versionType &&
            it.promptVersion == promptVersion
    }

    override suspend fun upsertArticleVariant(variant: ArticleVariantEntity) {
        variants.add(variant)
    }

    override suspend fun clearArticleVariants() {
        variants.clear()
    }

    override suspend fun getLexicalRequestCache(requestKey: String): LexicalRequestCacheEntity? =
        lexicalCache[requestKey]

    override suspend fun upsertLexicalRequestCache(entry: LexicalRequestCacheEntity) {
        lexicalCache[entry.requestKey] = entry
    }

    override suspend fun clearLexicalRequestCache() {
        lexicalCache.clear()
    }

    override suspend fun upsertLexicalEntry(entry: LexicalEntryEntity) {
        lexicalEntries.add(entry)
    }

    override suspend fun getLexicalEntry(
        sourceLang: String,
        targetLang: String,
        lemma: String,
        senseKey: String
    ): LexicalEntryEntity? = lexicalEntries.firstOrNull {
        it.sourceLang == sourceLang &&
            it.targetLang == targetLang &&
            it.lemma == lemma &&
            it.senseKey == senseKey
    }

    override suspend fun clearLexicalEntries() {
        lexicalEntries.clear()
    }

    override suspend fun searchArticleIdsFts(ftsQuery: String, limit: Int): List<String> =
        articlesFlow.value
            .filter {
                it.title.contains(ftsQuery, ignoreCase = true) ||
                    it.contentMarkdown.contains(ftsQuery, ignoreCase = true)
            }
            .take(limit)
            .map { it.id }
}
