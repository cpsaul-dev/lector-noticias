package dev.cpsaul.noticias.data.repository

import android.content.Context
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ActionKind
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.StorySourceItem
import dev.cpsaul.noticias.ai.StoredSummary
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ArticleTimelineEntity
import dev.cpsaul.noticias.data.local.FactCheckConfig
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDao
import dev.cpsaul.noticias.data.local.QuickActionCacheEntity
import dev.cpsaul.noticias.data.remote.AustriaFeedPolicy
import dev.cpsaul.noticias.data.remote.DiscoveredFeedResult
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.remote.OpmlParser
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.security.MessageDigest

data class SyncSummary(
    val feedsSynced: Int,
    val newArticlesCount: Int,
    val errors: List<String>
)

sealed interface AddFeedResult {
    data class Success(val feed: FeedEntity, val newArticlesCount: Int) : AddFeedResult
    data class Error(val message: String) : AddFeedResult
}

private const val STORY_SUMMARY_ACTION = "STORY_SUMMARY"
private const val TRANSLATE_BLOCK_ACTION = "TRANSLATE_BLOCK"

class NewsRepository(
    private val dao: NewsDao,
    private val fetcher: FeedNetworkFetcher,
    private val imageDiskCache: ImageDiskCache,
    val factCheckRepository: FactCheckRepository,
    val aiConnector: AIHubConnector,
    /** Idioma en el que responde la IA: el del sistema del móvil. */
    private val outputLanguage: () -> String = { java.util.Locale.getDefault().language.ifBlank { "es" } }
) {
    /** Idioma de salida de la IA para las tareas del lector (código ISO 639-1). */
    fun aiOutputLanguage(): String = outputLanguage().lowercase().take(2)

    fun observeFeeds(): Flow<List<FeedEntity>> = dao.observeFeeds()
    fun observeArticles(): Flow<List<ArticleEntity>> = dao.observeArticles()
    fun observeBookmarkedArticles(): Flow<List<ArticleEntity>> = dao.observeBookmarkedArticles()
    fun observeTimelines(): Flow<List<ArticleTimelineEntity>> = dao.observeTimelines()
    fun searchArticles(query: String): Flow<List<ArticleEntity>> = dao.searchArticles(query)

    suspend fun hasAnyArticles(): Boolean = dao.getExistingArticleIds().isNotEmpty()

    /**
     * Inicializa el catálogo semilla de ClaimReview offline y, si es el primer arranque sin fuentes,
     * registra las fuentes RSS reales por defecto (sin insertar artículos ficticios).
     */
    suspend fun ensureSeedData(context: Context) {
        factCheckRepository.ensureSeedCatalogLoaded(context)
        val stored = dao.getAllFeeds()
        if (stored.isNotEmpty()) {
            migrateAustrianFeeds(stored)
            return
        }
        val initialFeeds = FeedCatalog.defaultInitialSources.map { src ->
            FeedEntity(
                id = OpmlParser.feedIdForUrl(src.url),
                title = src.title,
                url = src.url,
                category = src.category,
                lastSyncedAt = 0L
            )
        }
        dao.upsertFeeds(initialFeeds)
    }

    /**
     * Austria = política y actualidad: pasa los feeds generales antiguos a su sección de
     * política y quita las noticias de deporte ya guardadas (nunca las guardadas en favoritos).
     */
    suspend fun migrateAustrianFeeds(stored: List<FeedEntity> = dao.getAllFeeds()) {
        val migrated = stored.mapNotNull { AustriaFeedPolicy.migrated(it) }
        if (migrated.isNotEmpty()) {
            dao.upsertFeeds(migrated)
            // Los generales mezclaban deporte sin marcarlo en la URL: se vacían y la sección los rellena.
            migrated.forEach { dao.deleteUnsavedArticlesOfFeed(it.id) }
        }
        val austrianIds = stored.filter { AustriaFeedPolicy.isAustrian(it) }.map { it.id }.toSet()
        if (austrianIds.isEmpty()) return
        dao.getAllArticlesOnce()
            .filter { it.feedId in austrianIds && !it.isBookmarked && AustriaFeedPolicy.isSport(it.url) }
            .forEach { dao.deleteArticleById(it.id) }
    }

    /**
     * Añade una fuente real normalizando URL/dominio, autodetectando RSS/Atom/JSON Feed
     * y sincronizando inmediatamente sus artículos reales.
     */
    suspend fun addAndSyncFeed(
        title: String,
        rawUrl: String,
        category: String
    ): AddFeedResult {
        val discovered = fetcher.discoverFeed(rawUrl)
        val (resolvedUrl, resolvedTitle) = when (discovered) {
            is DiscoveredFeedResult.Found -> discovered.feedUrl to title.trim().ifBlank { discovered.feedTitle }
            is DiscoveredFeedResult.NotFound -> return AddFeedResult.Error(discovered.reason)
        }

        val feed = FeedEntity(
            id = OpmlParser.feedIdForUrl(resolvedUrl),
            title = resolvedTitle.ifBlank { resolvedUrl },
            url = resolvedUrl,
            category = category.trim().ifBlank { "General" },
            lastSyncedAt = 0L
        )
        dao.upsertFeed(feed)

        val existingIds = dao.getExistingArticleIds().toSet()
        val syncResult = fetcher.fetchFeed(feed, existingIds)
        if (syncResult.error != null) {
            return AddFeedResult.Success(feed = feed, newArticlesCount = 0)
        }
        dao.upsertFeed(syncResult.feed)
        if (syncResult.newArticles.isNotEmpty()) {
            dao.upsertArticles(syncResult.newArticles)
        }
        return AddFeedResult.Success(
            feed = syncResult.feed,
            newArticlesCount = syncResult.newArticles.size
        )
    }

    suspend fun deleteFeed(feedId: String) {
        dao.deleteFeed(feedId)
    }

    suspend fun importOpml(opmlXml: String): Int {
        val feeds = OpmlParser.importOpml(opmlXml)
        if (feeds.isNotEmpty()) {
            dao.upsertFeeds(feeds)
        }
        return feeds.size
    }

    suspend fun exportOpml(): String = OpmlParser.exportOpml(dao.getAllFeeds())

    suspend fun syncSingleFeed(feedId: String): SyncSummary {
        val feed = dao.getAllFeeds().firstOrNull { it.id == feedId }
            ?: return SyncSummary(0, 0, listOf("Fuente no encontrada"))
        val existingIds = dao.getExistingArticleIds().toSet()
        val result = fetcher.fetchFeed(feed, existingIds)
        if (result.error != null) {
            return SyncSummary(1, 0, listOf("${feed.title}: ${result.error}"))
        }
        dao.upsertFeed(result.feed)
        if (result.newArticles.isNotEmpty()) {
            dao.upsertArticles(result.newArticles)
        }
        return SyncSummary(1, result.newArticles.size, emptyList())
    }

    suspend fun syncAllFeeds(
        claimReviewDumpUrl: String = "",
        syncOpenFactCheck: Boolean = true
    ): SyncSummary = coroutineScope {
        val feeds = dao.getAllFeeds()
        val existingIds = dao.getExistingArticleIds().toSet()
        // Each fetch can hold a 2 MB page plus its Jsoup DOM; keep peak memory low.
        val semaphore = Semaphore(2)

        val results = feeds.map { feed ->
            async {
                semaphore.withPermit {
                    fetcher.fetchFeed(feed, existingIds)
                }
            }
        }.awaitAll()

        var totalNew = 0
        val errors = mutableListOf<String>()

        for (result in results) {
            if (result.error != null) {
                errors += "${result.feed.title}: ${result.error}"
            } else {
                dao.upsertFeed(result.feed)
                if (result.newArticles.isNotEmpty()) {
                    dao.upsertArticles(result.newArticles)
                    totalNew += result.newArticles.size
                }
            }
        }

        if (syncOpenFactCheck) {
            runCatching { factCheckRepository.syncOpenFactCheckFeeds() }
        }
        if (claimReviewDumpUrl.isNotBlank()) {
            runCatching { factCheckRepository.syncRemoteDump(claimReviewDumpUrl) }
        }

        runCatching { trimStorage() }

        SyncSummary(
            feedsSynced = feeds.size,
            newArticlesCount = totalNew,
            errors = errors
        )
    }

    /**
     * The whole articles table is observed in memory, so it has to stay bounded:
     * drop non-bookmarked articles beyond the newest [MAX_STORED_ARTICLES] and cut
     * oversized bodies stored by older versions. Bookmarks are never deleted.
     */
    suspend fun trimStorage() {
        dao.truncateOversizedContent(FeedNetworkFetcher.MAX_MARKDOWN_CHARS)
        dao.trimArticlesToNewest(MAX_STORED_ARTICLES)
    }

    suspend fun markRead(articleId: String, isRead: Boolean = true) {
        dao.setArticleRead(articleId, isRead)
    }

    suspend fun toggleBookmark(article: ArticleEntity) {
        dao.setArticleBookmarked(article.id, !article.isBookmarked)
    }

    suspend fun deleteArticle(articleId: String) {
        dao.deleteArticleById(articleId)
    }

    suspend fun summarizeArticle(article: ArticleEntity): AIResult<String> {
        val lang = aiOutputLanguage()
        val result = aiConnector.executeTask(
            task = AITaskType.Summarize(
                article.id,
                article.contentMarkdown,
                outputLanguageCode = lang,
                title = article.title
            ),
            preference = AIExecutionPreference.PREFER_LOCAL
        )
        if (result is AIResult.Success && result.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK) {
            // Con el idioma, para volver a pedirlo si cambia el del móvil (StoredSummary).
            dao.updateArticleSummary(article.id, result.data, StoredSummary.encodeOrigin(result.executedOn, lang))
        }
        return result
    }

    suspend fun runQuickAction(article: ArticleEntity, action: ActionKind): AIResult<String> {
        val lang = aiOutputLanguage()
        val inputHash = sha256("$lang|${article.title}|" + article.contentMarkdown.take(4_000)).take(16)
        val cached = dao.getQuickActionCache(article.id, action.name, inputHash)
        if (cached != null) {
            return AIResult.Success(cached.outputResult, ExecutionTarget.LOCAL_ONNX_GEMMA)
        }
        val result = aiConnector.executeTask(
            task = AITaskType.QuickAction(action, article.contentMarkdown, outputLanguageCode = lang, title = article.title),
            preference = AIExecutionPreference.PREFER_LOCAL
        )
        if (result is AIResult.Success && result.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK) {
            dao.upsertQuickActionCache(
                QuickActionCacheEntity(
                    id = "${article.id}-${action.name}-$inputHash",
                    articleId = article.id,
                    actionType = action.name,
                    inputHash = inputHash,
                    outputResult = result.data,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        return result
    }

    /**
     * Traduce un bloque del cuerpo del artículo (el lector lo pone en lugar del original).
     * Cada bloque se guarda en la caché de acciones rápidas con su propio hash.
     */
    suspend fun translateBlock(articleId: String, block: String): AIResult<String> {
        val lang = aiOutputLanguage()
        val inputHash = sha256("$lang|$block").take(16)
        val cached = dao.getQuickActionCache(articleId, TRANSLATE_BLOCK_ACTION, inputHash)
        if (cached != null) {
            return AIResult.Success(cached.outputResult, ExecutionTarget.LOCAL_ONNX_GEMMA)
        }
        val result = aiConnector.executeTask(
            task = AITaskType.QuickAction(ActionKind.TRANSLATE, block, outputLanguageCode = lang),
            preference = AIExecutionPreference.PREFER_LOCAL
        )
        if (result is AIResult.Success && result.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK && result.data.isNotBlank()) {
            dao.upsertQuickActionCache(
                QuickActionCacheEntity(
                    id = "$articleId-$TRANSLATE_BLOCK_ACTION-$inputHash",
                    articleId = articleId,
                    actionType = TRANSLATE_BLOCK_ACTION,
                    inputHash = inputHash,
                    outputResult = result.data,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        return result
    }

    suspend fun fetchCoverageMatrix(clusterId: String, headlinesBySource: Map<String, String>): AIResult<String> =
        aiConnector.executeTask(
            task = AITaskType.FetchCoverageMatrix(clusterId, headlinesBySource, outputLanguageCode = aiOutputLanguage()),
            preference = AIExecutionPreference.PREFER_LOCAL
        )

    /**
     * Resumen combinado de una historia con varias fuentes. Solo envía titulares y entradillas
     * (nunca el texto completo) y se guarda en la caché de acciones rápidas por historia y entrada.
     */
    suspend fun summarizeStory(
        story: BriefingStory,
        sourceNameOf: (ArticleEntity) -> String
    ): AIResult<String> {
        val items = story.articles.map { article ->
            StorySourceItem(
                sourceName = sourceNameOf(article),
                title = article.title,
                lead = ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown.take(2_000))
            )
        }
        val lang = aiOutputLanguage()
        val inputHash = sha256("$lang|" + items.joinToString("\n") { "${it.sourceName}|${it.title}|${it.lead}" }).take(16)
        val cached = dao.getQuickActionCache(story.lead.id, STORY_SUMMARY_ACTION, inputHash)
        if (cached != null) {
            return AIResult.Success(cached.outputResult, ExecutionTarget.LOCAL_ONNX_GEMMA)
        }
        val result = aiConnector.executeTask(
            task = AITaskType.SummarizeStory(story.lead.id, items, outputLanguageCode = lang),
            preference = AIExecutionPreference.PREFER_LOCAL
        )
        if (result is AIResult.Success && result.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK && result.data.isNotBlank()) {
            dao.upsertQuickActionCache(
                QuickActionCacheEntity(
                    id = "${story.lead.id}-$STORY_SUMMARY_ACTION-$inputHash",
                    articleId = story.lead.id,
                    actionType = STORY_SUMMARY_ACTION,
                    inputHash = inputHash,
                    outputResult = result.data,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        return result
    }

    suspend fun verifyArticle(
        article: ArticleEntity,
        config: FactCheckConfig,
        languageCode: String = "es"
    ): List<ClaimReviewEntry> = factCheckRepository.verifyArticle(article, config, languageCode)

    fun imageCacheSizeBytes(): Long = imageDiskCache.sizeBytes()

    suspend fun clearCaches() {
        imageDiskCache.clear()
        dao.clearQuickActionCache()
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** Non-bookmarked articles kept on the device (newest first). */
        const val MAX_STORED_ARTICLES = 600
    }
}
