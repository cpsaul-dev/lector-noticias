package dev.cpsaul.noticias.data.repository

import android.content.Context
import dev.cpsaul.noticias.ai.AIExecutionPreference
import dev.cpsaul.noticias.ai.AIHubConnector
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.AITaskType
import dev.cpsaul.noticias.ai.ActionKind
import dev.cpsaul.noticias.ai.DeepLClient
import dev.cpsaul.noticias.ai.DeepLError
import dev.cpsaul.noticias.ai.DeepLMarkdown
import dev.cpsaul.noticias.ai.DeepLResult
import dev.cpsaul.noticias.ai.DeepLUsage
import dev.cpsaul.noticias.ai.OnDeviceError
import dev.cpsaul.noticias.ai.OnDeviceLanguages
import dev.cpsaul.noticias.ai.OnDeviceResult
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.SearchPlan
import dev.cpsaul.noticias.ai.SourceText
import dev.cpsaul.noticias.ai.StorySourceItem
import dev.cpsaul.noticias.ai.StoredSummary
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ArticleLimits
import dev.cpsaul.noticias.data.local.ArticleTimelineEntity
import dev.cpsaul.noticias.data.local.FactCheckConfig
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDao
import dev.cpsaul.noticias.data.local.QuickActionCacheEntity
import dev.cpsaul.noticias.data.local.SavedArchiveFeed
import dev.cpsaul.noticias.data.remote.AustriaFeedPolicy
import dev.cpsaul.noticias.data.remote.DiscoveredFeedResult
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.remote.FeedPacks
import dev.cpsaul.noticias.data.remote.OpmlParser
import dev.cpsaul.noticias.data.remote.WebText
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.FeedCategories
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.security.MessageDigest

data class SyncSummary(
    val feedsSynced: Int,
    val newArticlesCount: Int,
    val errors: List<String>,
    /** Ninguna fuente contestó (1.34.0): hay wifi o datos, pero no internet. */
    val noConnection: Boolean = false
)

sealed interface AddFeedResult {
    data class Success(val feed: FeedEntity, val newArticlesCount: Int) : AddFeedResult
    data class Error(val message: String) : AddFeedResult
}

private const val OUTSIDE_SEARCH_FAILED =
    "Google News y Wikipedia no responden. Revisa la conexión y prueba otra vez."
/** Cuántas noticias busca «Contexto»: con página y en total. Con el modelo del móvil caben menos. */
private const val RELATED_PAGES = 12
private const val RELATED_TOTAL = 36
private const val COMPACT_RELATED_PAGES = 5
private const val COMPACT_RELATED_TOTAL = 12
private const val STORY_SUMMARY_ACTION = "STORY_SUMMARY"
private const val TRANSLATE_BLOCK_ACTION = "TRANSLATE_BLOCK"
private const val TRANSLATE_DEEPL_ACTION = "TRANSLATE_DEEPL"
private const val TRANSLATE_GOOGLE_ACTION = "TRANSLATE_GOOGLE_ON_DEVICE"

class NewsRepository(
    private val dao: NewsDao,
    private val fetcher: FeedNetworkFetcher,
    private val imageDiskCache: ImageDiskCache,
    val factCheckRepository: FactCheckRepository,
    val aiConnector: AIHubConnector,
    /** Idioma en el que responde la IA: el del sistema del móvil. */
    private val outputLanguage: () -> String = { java.util.Locale.getDefault().language.ifBlank { "es" } },
    /** Búsqueda de otros medios en internet para el contraste (Google News, sin clave). */
    private val webNewsSearch: dev.cpsaul.noticias.data.remote.WebNewsSearch = dev.cpsaul.noticias.data.remote.WebNewsSearch(),
    /** Traducción con DeepL (1.13.0): la clave la pone el usuario en Ajustes. */
    private val deepL: DeepLClient = DeepLClient(),
    private val deepLApiKey: () -> String = { "" },
    private val deepLConsent: () -> Boolean = { false },
    /** Lo que cada medio tiene arriba en su feed (1.31.0); null en tests que no lo miran. */
    private val prominenceStore: dev.cpsaul.noticias.data.local.FeedProminenceStore? = null,
    /** ¿Hay red? (1.34.0) Sin ella no se llama a DeepL. */
    private val isOnline: () -> Boolean = { true },
    /** Traducción en el móvil (1.38.0), para cuando DeepL no puede. */
    private val onDeviceTranslator: dev.cpsaul.noticias.ai.OnDeviceTranslator? = null,
    /** Páginas de fuera del artículo para «Preguntar» (2.3.0). */
    private val outsideSearch: dev.cpsaul.noticias.data.remote.OutsideSearch = dev.cpsaul.noticias.data.remote.OutsideSearch()
) {
    /** Corta las descargas de noticias en curso (al irse la red). */
    fun cancelPendingDownloads() = fetcher.cancelPending()

    /** Idioma de salida de la IA para las tareas del lector (código ISO 639-1). */
    fun aiOutputLanguage(): String = outputLanguage().lowercase().take(2)

    fun observeFeeds(): Flow<List<FeedEntity>> = dao.observeFeeds()
    /**
     * Las listas (1.26.0): cuerpo recortado, ver [dev.cpsaul.noticias.data.local.ArticleBodies].
     * Quien necesite el texto entero (lector, IA, audio) usa [withFullBody].
     */
    fun observeArticles(): Flow<List<ArticleEntity>> = dao.observeArticleList()
        .map { rows -> dev.cpsaul.noticias.data.local.ArticleBodies.record(rows) }
        .healingCursorFailures()

    /** El artículo con su cuerpo entero (lo lee de la base de datos solo si venía recortado). */
    suspend fun withFullBody(article: ArticleEntity): ArticleEntity {
        if (!dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(article)) return article
        val body = runCatching { dao.getArticleBody(article.id) }.getOrNull() ?: return article
        return article.copy(contentMarkdown = body)
    }
    /**
     * Si al artículo le falta texto, lo baja de su página y lo guarda (1.42.0): el feed traía solo un
     * extracto, o no dio tiempo a bajar la página al sincronizar. Solo cambia el texto si el nuevo es
     * bastante más largo. Devuelve el artículo completo, o null si se queda como estaba.
     */
    suspend fun completeArticle(article: ArticleEntity): ArticleEntity? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            betterText(withFullBody(article))?.also { dao.updateArticleBody(it.id, it.contentMarkdown, it.isTruncated) }
        }

    /** [stored] con el texto de su página, si le falta texto o lo tiene roto y el nuevo es mejor; no lo guarda. */
    private suspend fun betterText(stored: ArticleEntity): ArticleEntity? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (!needsFullText(stored)) return@withContext null
            val page = fetcher.fetchFullText(stored.url) ?: return@withContext null
            // 2.12.1: a un texto con tildes rotas no le falta nada, solo hay que leerlo bien.
            val brokenBefore = stored.contentMarkdown.count { it == WebText.BROKEN }
            val repairs = brokenBefore > 0 && page.text.count { it == WebText.BROKEN } < brokenBefore
            val minLength = stored.contentMarkdown.length * if (repairs) REPAIR_MIN_LENGTH else FULL_TEXT_MIN_GAIN
            if (page.text.length < minLength ||
                !dev.cpsaul.noticias.domain.engine.ArticlePage.covers(page.text, stored.contentMarkdown)
            ) {
                return@withContext null
            }
            stored.copy(contentMarkdown = page.text, isTruncated = page.truncated)
        }

    /** Artículos con tildes rotas que ya se intentaron arreglar desde que se abrió la app. */
    private val repairTried: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /**
     * Noticias guardadas antes de la 2.12.1 con «�» en lugar de tildes y eñes: se vuelve a leer la
     * página de cada una, como mucho [maxPages] por vez. Devuelve cuántas quedan arregladas.
     */
    suspend fun repairBrokenTexts(maxPages: Int = REPAIR_PAGES_PER_RUN): Int =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val repaired = dao.articleIdsWithText(WebText.BROKEN.toString())
                .filterNot { it in repairTried }
                .take(maxPages)
                .mapNotNull { id ->
                    repairTried += id
                    dao.getArticleById(id)?.let { betterText(it) }
                }
            // Todos juntos: una escritura por noticia rehacía la Portada cada vez (1.33.0).
            if (repaired.isNotEmpty()) dao.updateArticleBodies(repaired)
            repaired.size
        }

    fun observeBookmarkedArticles(): Flow<List<ArticleEntity>> =
        dao.observeBookmarkedArticles().healingCursorFailures()

    /**
     * 1.13.5: si una fila no se puede leer del cursor, recorta las filas grandes en SQL y vuelve a
     * leer (hasta 3 veces) en vez de cerrar la app.
     */
    private fun <T> Flow<T>.healingCursorFailures(): Flow<T> = retryWhen { cause, attempt ->
        if (attempt < 3 && ArticleLimits.isCursorReadFailure(cause)) {
            runCatching { ArticleLimits.capStoredRows(dao) }.onFailure { if (it is CancellationException) throw it }
            true
        } else {
            false
        }
    }
    fun observeTimelines(): Flow<List<ArticleTimelineEntity>> = dao.observeTimelines()
    fun searchArticles(query: String): Flow<List<ArticleEntity>> = dao.searchArticles(query)

    suspend fun hasAnyArticles(): Boolean = dao.getExistingArticleIds().isNotEmpty()

    /** Última vez que alguna fuente se sincronizó (0 si nunca). */
    suspend fun lastSyncAt(): Long = dao.getAllFeeds().maxOfOrNull { it.lastSyncedAt } ?: 0L

    /**
     * Inicializa el catálogo semilla de ClaimReview offline y, si es el primer arranque sin fuentes,
     * registra las fuentes RSS reales por defecto (sin insertar artículos ficticios).
     */
    suspend fun ensureSeedData(context: Context) {
        factCheckRepository.ensureSeedCatalogLoaded(context)
        val stored = dao.getAllFeeds()
        if (stored.isNotEmpty()) {
            migrateAustrianFeeds(stored)
            migrateMovedFeeds(stored)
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
     * Paquete de medios de un país (1.15.0): añade las fuentes que faltan en la categoría del
     * paquete, sin tocar las que ya estén (en su categoría de siempre). Devuelve cuántas son nuevas;
     * se sincronizan después todas juntas.
     */
    suspend fun addFeedPack(pack: dev.cpsaul.noticias.data.remote.FeedPack): Int {
        val stored = dao.getAllFeeds()
        val category = FeedCategories.resolve(pack.category, stored.map { it.category })
        val fresh = dev.cpsaul.noticias.data.remote.FeedPacks.missing(pack, stored.map { it.url }).map { src ->
            FeedEntity(
                id = OpmlParser.feedIdForUrl(src.url),
                title = src.title,
                url = src.url,
                category = category,
                lastSyncedAt = 0L
            )
        }
        if (fresh.isNotEmpty()) dao.upsertFeeds(fresh)
        return fresh.size
    }

    /**
     * Añade la categoría Recetas con sus fuentes por defecto, sin tocar las que ya estén.
     * Devuelve cuántas fuentes nuevas hay.
     */
    suspend fun addDefaultRecipeSources(): Int {
        val stored = dao.getAllFeeds()
        val urls = stored.map { it.url }.toSet()
        val category = FeedCategories.resolve(FeedCatalog.RECIPES, stored.map { it.category })
        val fresh = FeedCatalog.defaultRecipeSources.filter { it.url !in urls }.map { src ->
            FeedEntity(
                id = OpmlParser.feedIdForUrl(src.url),
                title = src.title,
                url = src.url,
                category = category,
                lastSyncedAt = 0L
            )
        }
        if (fresh.isNotEmpty()) dao.upsertFeeds(fresh)
        return fresh.size
    }

    /**
     * Austria = política y actualidad: pasa los feeds generales antiguos a su sección de
     * política y quita las noticias de deporte ya guardadas (nunca las guardadas en favoritos).
     */
    /** Fuentes cuyo feed cambió de dirección ([FeedCatalog.movedUrls]): se apuntan a la nueva. */
    suspend fun migrateMovedFeeds(stored: List<FeedEntity>) {
        val moved = FeedCatalog.movedUrls.mapKeys { FeedPacks.normalize(it.key) }
        stored.forEach { feed ->
            val to = moved[FeedPacks.normalize(feed.url)] ?: return@forEach
            dao.updateFeedDetails(feed.id, feed.title, to, feed.category)
        }
    }

    suspend fun migrateAustrianFeeds(stored: List<FeedEntity>) {
        val migrated = stored.mapNotNull { AustriaFeedPolicy.migrated(it) }
        if (migrated.isNotEmpty()) {
            dao.upsertFeeds(migrated)
            // Los generales mezclaban deporte sin marcarlo en la URL: se vacían y la sección los rellena.
            migrated.forEach { dao.deleteUnsavedArticlesOfFeed(it.id) }
        }
        val austrianIds = stored.filter { AustriaFeedPolicy.isAustrian(it) }.map { it.id }.toSet()
        if (austrianIds.isEmpty()) return
        // 1.13.5: solo id, dirección y guardado; leer la tabla entera con el cuerpo cerraba la app
        // cuando una fila no cabía en el cursor (CursorWindow).
        dao.getArticleRefsOfFeeds(austrianIds.toList())
            .filter { !it.isBookmarked && AustriaFeedPolicy.isSport(it.url) }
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

        val owners = loadOwners()
        val syncResult = fetcher.fetchFeed(feed, ArticleOwnership.knownItemIds(feed.id, owners))
        if (syncResult.error != null) {
            return AddFeedResult.Success(feed = feed, newArticlesCount = 0)
        }
        val saved = saveSyncResult(feed, syncResult.feed, syncResult.newArticles, owners, syncResult.editorialTopItemIds)
        return AddFeedResult.Success(
            feed = syncResult.feed,
            newArticlesCount = saved
        )
    }

    suspend fun deleteFeed(feedId: String) {
        keepBookmarksOf(dao.getAllFeeds().filter { it.id == feedId })
        dao.deleteFeed(feedId)
    }

    /** Antes de borrar fuentes, sus guardados pasan a la fuente oculta: un favorito no se borra nunca. */
    private suspend fun keepBookmarksOf(feeds: List<FeedEntity>) {
        if (feeds.isEmpty()) return
        dao.insertFeedIfMissing(SavedArchiveFeed.entity())
        feeds.forEach { dao.moveBookmarkedArticles(it.id, SavedArchiveFeed.ID, it.title) }
    }

    /** Cambia nombre, dirección o categoría de una fuente. Sus artículos van con ella. */
    suspend fun updateFeed(feedId: String, title: String, url: String, category: String) {
        val feed = dao.getAllFeeds().firstOrNull { it.id == feedId } ?: return
        val cleanUrl = url.trim().ifBlank { feed.url }
        dao.updateFeedDetails(feedId, title.trim().ifBlank { feed.title }, cleanUrl, category)
        if (cleanUrl != feed.url) {
            // Otra dirección: se vuelve a pedir entera, sin la caché ni la espera de la anterior.
            dao.updateFeedSyncState(feedId, feed.lastSyncedAt, null, null, 0, 0L)
        }
    }

    /**
     * Crea o edita una categoría: [original] es su nombre actual (null si es nueva), [name] el
     * nuevo y [memberIds] las fuentes que debe tener. Las que se quitan pasan a «General».
     */
    suspend fun saveCategory(original: String?, name: String, memberIds: Set<String>) {
        val before = if (original == null) emptyList() else dao.getAllFeeds().filter { it.category == original }
        if (original != null && original != name) dao.renameCategory(original, name)
        val removed = before.map { it.id }.filterNot { it in memberIds }
        if (removed.isNotEmpty() && name != FeedCategories.DEFAULT) {
            dao.setFeedsCategory(removed, FeedCategories.DEFAULT)
        }
        if (memberIds.isNotEmpty()) dao.setFeedsCategory(memberIds.toList(), name)
    }

    /** Borra una categoría: sus fuentes pasan a «General» o se eliminan con sus artículos. */
    suspend fun deleteCategory(name: String, deleteFeeds: Boolean) {
        if (deleteFeeds) {
            keepBookmarksOf(dao.getAllFeeds().filter { it.category == name })
            dao.deleteFeedsInCategory(name)
        } else if (name != FeedCategories.DEFAULT) {
            dao.renameCategory(name, FeedCategories.DEFAULT)
        }
    }

    /** ¿Sigue publicada la página original, cambió el titular, dice el medio que la corrigió? (1.22.0, sin IA) */
    suspend fun checkOriginalPage(article: ArticleEntity): dev.cpsaul.noticias.domain.engine.PageCheckResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.cpsaul.noticias.domain.engine.PageChecks.evaluate(
                articleUrl = article.url,
                storedTitle = article.title,
                publishedAt = article.publishedAt,
                page = fetcher.fetchPageForCheck(article.url)
            )
        }

    private suspend fun loadOwners(): MutableMap<String, String> =
        dao.getArticleOwners().associateTo(HashMap()) { it.id to it.feedId }

    /**
     * Guarda el resultado de sincronizar [original]: solo el estado de la sincronización (no
     * pisa una edición del usuario hecha mientras tanto) y los artículos nuevos, cada uno con un
     * id que es solo de esta fuente. Devuelve cuántos artículos se guardaron.
     */
    private suspend fun saveSyncResult(
        original: FeedEntity,
        synced: FeedEntity,
        newArticles: List<ArticleEntity>,
        owners: MutableMap<String, String>,
        editorialTopItemIds: List<String>? = null
    ): Int {
        val claimed = ArticleOwnership.claim(newArticles, owners)
        // Antes de tocar la base de datos: su cambio rehace la Portada, que ya debe ver el orden nuevo.
        recordProminence(synced.id, editorialTopItemIds, owners)
        // 1.33.0: una sola transacción por fuente, así la lista se relee una vez y no cuatro.
        dao.saveFeedSync(
            state = synced,
            originalUrl = original.url,
            fillTitle = original.title.isBlank() && synced.title.isNotBlank(),
            newArticles = claimed.map(ArticleLimits::capped)
        )
        return claimed.size
    }

    private fun recordProminence(feedId: String, editorialTopItemIds: List<String>?, owners: Map<String, String>) {
        val store = prominenceStore ?: return
        if (editorialTopItemIds == null) return
        store.record(feedId, editorialTopItemIds.mapNotNull { ArticleOwnership.storedId(feedId, it, owners) })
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
        val owners = loadOwners()
        val result = fetcher.fetchFeed(feed, ArticleOwnership.knownItemIds(feed.id, owners), ignoreBackoff = true)
        if (result.error != null) {
            return SyncSummary(1, 0, listOf("${feed.title}: ${result.error}"))
        }
        val saved = saveSyncResult(feed, result.feed, result.newArticles, owners, result.editorialTopItemIds)
        return SyncSummary(1, saved, emptyList())
    }

    suspend fun syncAllFeeds(
        claimReviewDumpUrl: String = "",
        syncOpenFactCheck: Boolean = true,
        /** Al tocar «Actualizar» no se respeta la espera por fallos: sin red, cada fuente acumulaba horas de espera. */
        ignoreBackoff: Boolean = false,
        /** Fuentes terminadas y total, cada vez que acaba una (mueve el muelle de la cabecera, 2.6.0). */
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): SyncSummary = coroutineScope {
        val feeds = dao.getAllFeeds()
        val owners = loadOwners()
        // Each fetch can hold a 2 MB page plus its Jsoup DOM; keep peak memory low.
        val semaphore = Semaphore(2)

        var totalNew = 0
        val errors = mutableListOf<String>()
        // Cada fuente se guarda en cuanto termina (antes se esperaba a todas: una lenta, como las
        // de recetas, dejaba la app cargando sin mostrar nada). El cerrojo mantiene el guardado
        // de una en una: si dos fuentes traen la misma noticia, cada una se queda la suya.
        val saveLock = Mutex()
        // 1.34.0: si las primeras fuentes no contestan y ninguna lo ha hecho, no hay internet: las
        // demás no se piden. Antes se esperaba el tiempo límite de cada una, minutos enteros.
        val silent = java.util.concurrent.atomic.AtomicInteger(0)
        val anyAnswer = java.util.concurrent.atomic.AtomicBoolean(false)
        fun looksOffline() = !anyAnswer.get() && silent.get() >= minOf(OFFLINE_AFTER_SILENT_FEEDS, feeds.size)
        var finished = 0
        /** true si la fuente se ha pedido; false si se ha saltado porque parecía que no había internet. */
        suspend fun syncOne(feed: FeedEntity): Boolean {
            val known = ArticleOwnership.knownItemIds(feed.id, owners)
            val result = semaphore.withPermit {
                if (looksOffline()) {
                    null
                } else {
                    fetcher.fetchFeed(feed, known, ignoreBackoff = ignoreBackoff).also {
                        if (it.error == FeedNetworkFetcher.NO_RESPONSE) silent.incrementAndGet() else anyAnswer.set(true)
                    }
                }
            } ?: return false
            saveLock.withLock {
                if (result.error != null) {
                    errors += "${result.feed.title}: ${result.error}"
                } else {
                    totalNew += saveSyncResult(feed, result.feed, result.newArticles, owners, result.editorialTopItemIds)
                }
                onProgress(++finished, feeds.size)
            }
            return true
        }
        val asked = feeds.map { feed -> async { syncOne(feed) } }.awaitAll()
        // Si al final sí contestó una fuente lenta, había internet: se piden las que se saltaron (1.43.1).
        if (anyAnswer.get()) {
            feeds.filterIndexed { index, _ -> !asked[index] }.map { feed -> async { syncOne(feed) } }.awaitAll()
        }

        if (feeds.isNotEmpty() && looksOffline()) {
            return@coroutineScope SyncSummary(feeds.size, 0, errors, noConnection = true)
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
     * La tabla de artículos se observa entera en memoria, así que tiene tope: por fuente y en
     * total, repartido entre fuentes (ver [ArticleRetention]). Los guardados no se borran nunca.
     */
    /**
     * [capRows] (1.26.0): recortar en SQL las filas enormes recorre la tabla entera; al abrir la
     * app basta con hacerlo una vez por versión (lo nuevo ya se guarda recortado).
     */
    suspend fun trimStorage(capRows: Boolean = true) = trimArticles(dao, capRows)

    suspend fun markRead(articleId: String, isRead: Boolean = true) {
        dao.setArticleRead(articleId, isRead)
    }

    suspend fun toggleBookmark(article: ArticleEntity) {
        dao.setArticleBookmarked(article.id, !article.isBookmarked)
    }

    suspend fun deleteArticle(articleId: String) {
        dao.deleteArticleById(articleId)
    }

    /**
     * Resumen ejecutivo. Antes de enseñarlo o guardarlo pasa por [GroundingChecker] (P0): las líneas
     * con cifras, nombres o etiquetas que no están en el artículo se quitan, y si se pierde más de
     * un tercio no se enseña nada.
     */
    suspend fun summarizeArticle(article: ArticleEntity): AIResult<dev.cpsaul.noticias.ai.GroundedText> {
        val lang = aiOutputLanguage()
        // 1.8.1: medio, fecha, opinión o sátira y si el texto está completo van a la IA en una línea aparte.
        val meta = dev.cpsaul.noticias.ai.ArticleMeta.of(article)
        val result = aiConnector.executeTask(
            task = AITaskType.Summarize(
                article.id,
                article.contentMarkdown,
                outputLanguageCode = lang,
                title = article.title,
                meta = meta
            ),
            preference = AIExecutionPreference.PREFER_LOCAL
        )
        if (result !is AIResult.Success) return result as AIResult.Error
        val grounded = dev.cpsaul.noticias.ai.GroundedText.fromLines(
            output = result.data,
            sources = listOf(article.title, article.contentMarkdown, meta.promptLine()),
            outputLanguage = lang,
            sourceLanguage = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        )
        if (result.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK && grounded.text != null) {
            // Con el idioma, para volver a pedirlo si cambia el del móvil (StoredSummary).
            dao.updateArticleSummary(article.id, grounded.text.take(ArticleLimits.MAX_SUMMARY), StoredSummary.encodeOrigin(result.executedOn, lang))
        }
        return AIResult.Success(grounded, result.executedOn)
    }

    /**
     * «Preguntar» (1.12.0): una pregunta abierta sobre el artículo. Sin caché ni memoria: cada pregunta
     * va con el artículo y, como mucho, las dos últimas respuestas ya comprobadas de esta lectura.
     */
    suspend fun askArticle(
        article: ArticleEntity,
        question: String,
        previous: List<dev.cpsaul.noticias.ai.AskContext>
    ): AIResult<String> = aiConnector.executeTask(
        task = AITaskType.AskArticle(
            articleId = article.id,
            question = question,
            content = article.contentMarkdown,
            outputLanguageCode = aiOutputLanguage(),
            title = article.title,
            meta = dev.cpsaul.noticias.ai.ArticleMeta.of(article),
            previous = previous
        ),
        preference = AIExecutionPreference.PREFER_LOCAL
    )

    /**
     * «Buscar también fuera» (2.3.0): busca, baja las páginas, pregunta solo con ellas y comprueba cada
     * frase. Con ChatGPT busca ChatGPT; con AiHub, que no puede, busca la app en Google News y Wikipedia.
     * Nunca se pasa de una fuente de IA a la otra: si la búsqueda falla, se devuelve el error.
     */
    suspend fun askOutside(
        article: ArticleEntity,
        question: String,
        previous: List<dev.cpsaul.noticias.ai.AskContext>
    ): AIResult<dev.cpsaul.noticias.ai.WebAnswer> {
        val lang = aiOutputLanguage()
        val found = aiConnector.searchWeb(
            dev.cpsaul.noticias.ai.WebSearchQuery(question, article.title, previous.map { it.question }, lang)
        )
        val links = when (found) {
            is AIResult.Error -> return found
            is AIResult.Success -> found.data
            null -> try {
                val detected = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
                outsideSearch.find(question, article.title, lang, detected)
            } catch (_: java.io.IOException) {
                return AIResult.Error(dev.cpsaul.noticias.ai.AIException.RemoteError(OUTSIDE_SEARCH_FAILED))
            }
        }
        val pages = outsideSearch.download(links, excludedUrl = article.url)
        if (pages.isEmpty()) {
            val target = (found as? AIResult.Success)?.executedOn ?: ExecutionTarget.DETERMINISTIC_FALLBACK
            return AIResult.Success(dev.cpsaul.noticias.ai.WebAnswer(dev.cpsaul.noticias.ai.WebAskStatus.NOT_FOUND), target)
        }
        val charsPerPage = if (found != null) {
            dev.cpsaul.noticias.ai.WebQuestions.CLOUD_CHARS_PER_PAGE
        } else {
            dev.cpsaul.noticias.ai.WebQuestions.LOCAL_TOTAL_CHARS / pages.size
        }
        val task = AITaskType.AskWeb(article.id, question, article.title, pages, charsPerPage, lang, previous)
        return when (val res = aiConnector.executeTask(task, AIExecutionPreference.PREFER_LOCAL)) {
            is AIResult.Error -> res
            is AIResult.Success -> AIResult.Success(
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { dev.cpsaul.noticias.ai.WebQuestions.parse(res.data, pages, lang) }
                    .copy(origin = res.executedOn),
                res.executedOn
            )
        }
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

    /**
     * Traduce bloques Markdown del artículo con DeepL, línea a línea, con las mismas marcas de Markdown y
     * los mismos saltos de línea. Cada bloque se guarda en caché para no gastar el cupo dos veces.
     * 1.25.0: los bloques que no están en caché van todos juntos ([DeepLMarkdown.translateBlocks] y
     * [DeepLClient.translateAll]), en vez de una petición por bloque. [targetLanguage] por defecto es el
     * idioma del móvil; las frases de Aprender piden el idioma de explicación.
     * Sin clave o sin el permiso de enviar el texto a DeepL, no se llama a nada.
     */
    suspend fun translateBlocksWithDeepL(
        articleId: String,
        blocks: List<String>,
        targetLanguage: String = aiOutputLanguage(),
        /** Solo lo ya guardado: si falta algo, no se llama a DeepL (1.38.0, cupo agotado). */
        cacheOnly: Boolean = false
    ): DeepLResult<DeepLTranslatedBlocks> {
        val lang = targetLanguage.lowercase().take(2)
        val hashes = blocks.map { sha256("deepl|$lang|$it").take(16) }
        val out = arrayOfNulls<String>(blocks.size)
        // Lo ya traducido sale del móvil, sin red ni clave (lectura sin conexión, 1.21.0).
        hashes.forEachIndexed { i, hash ->
            out[i] = dao.getQuickActionCache(articleId, TRANSLATE_DEEPL_ACTION, hash)?.outputResult
        }
        val missing = blocks.indices.filter { out[it] == null }
        if (missing.isEmpty()) return DeepLResult.Success(DeepLTranslatedBlocks(out.map { it.orEmpty() }, charsSent = 0))
        if (cacheOnly) return DeepLResult.Failure(DeepLError.NETWORK)
        val key = deepLApiKey().trim()
        if (key.isEmpty()) return DeepLResult.Failure(DeepLError.NO_KEY)
        if (!deepLConsent()) return DeepLResult.Failure(DeepLError.NO_CONSENT)
        if (!isOnline()) return DeepLResult.Failure(DeepLError.NETWORK)
        var charsSent = 0
        val res = DeepLMarkdown.translateBlocks(missing.map { blocks[it] }) { texts ->
            charsSent = texts.sumOf { it.length }
            deepL.translateAll(key, texts, lang)
        }
        val translated = when (res) {
            is DeepLResult.Failure -> return res
            is DeepLResult.Success -> res.data
        }
        val now = System.currentTimeMillis()
        missing.forEachIndexed { k, i ->
            out[i] = translated[k]
            dao.upsertQuickActionCache(
                QuickActionCacheEntity(
                    id = "$articleId-$TRANSLATE_DEEPL_ACTION-${hashes[i]}",
                    articleId = articleId,
                    actionType = TRANSLATE_DEEPL_ACTION,
                    inputHash = hashes[i],
                    outputResult = translated[k],
                    createdAt = now
                )
            )
        }
        return DeepLResult.Success(DeepLTranslatedBlocks(out.map { it.orEmpty() }, charsSent))
    }

    /**
     * Traduce los bloques en el móvil con ML Kit (1.38.0), línea a línea como con DeepL. Tiene su propia
     * caché: nunca se guarda como si fuera de DeepL. Es un traductor, no IA generativa: su salida tampoco
     * pasa por `GroundingChecker`. O salen todos los bloques o ninguno.
     */
    suspend fun translateBlocksOnDevice(
        articleId: String,
        blocks: List<String>,
        sourceLanguage: String,
        targetLanguage: String = aiOutputLanguage()
    ): OnDeviceResult {
        val hashes = blocks.map { sha256("mlkit|$sourceLanguage|$targetLanguage|$it").take(16) }
        val out = hashes.map { dao.getQuickActionCache(articleId, TRANSLATE_GOOGLE_ACTION, it)?.outputResult }.toMutableList()
        val pending = blocks.indices.filter { out[it] == null }
        if (pending.isEmpty()) return OnDeviceResult.Success(out.map { it.orEmpty() })
        if (sourceLanguage == "unknown") return OnDeviceResult.Failure(OnDeviceError.UNKNOWN_LANGUAGE)
        val translator = onDeviceTranslator ?: return OnDeviceResult.Failure(OnDeviceError.FAILED)
        try {
            val missing = OnDeviceLanguages.missing(sourceLanguage, targetLanguage, translator.downloadedLanguages())
            if (missing.isNotEmpty()) return OnDeviceResult.Failure(OnDeviceError.MISSING_LANGUAGE, missing)
            val lines = pending.map { DeepLMarkdown.lines(blocks[it]) }
            val texts = lines.map { DeepLMarkdown.textsToTranslate(it) }
            val translated = translator.translate(texts.flatten(), sourceLanguage, targetLanguage)
            check(translated.size == texts.sumOf { it.size }) { "ML Kit devolvió ${translated.size} textos" }
            var next = 0
            val now = System.currentTimeMillis()
            pending.forEachIndexed { k, i ->
                val text = DeepLMarkdown.rebuild(lines[k], translated.subList(next, next + texts[k].size))
                next += texts[k].size
                out[i] = text
                dao.upsertQuickActionCache(
                    QuickActionCacheEntity(
                        id = "$articleId-$TRANSLATE_GOOGLE_ACTION-${hashes[i]}",
                        articleId = articleId,
                        actionType = TRANSLATE_GOOGLE_ACTION,
                        inputHash = hashes[i],
                        outputResult = text,
                        createdAt = now
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return OnDeviceResult.Failure(OnDeviceError.FAILED, cause = e)
        } catch (e: LinkageError) {
            // El emulador x86_64 no lleva la librería nativa (ver build.gradle.kts).
            return OnDeviceResult.Failure(OnDeviceError.FAILED, cause = e)
        }
        return OnDeviceResult.Success(out.map { it.orEmpty() })
    }

    /** Uso del mes de la cuenta de DeepL (caracteres usados y límite); null sin clave. */
    suspend fun deepLUsage(): DeepLResult<DeepLUsage>? {
        val key = deepLApiKey().trim()
        if (key.isEmpty()) return null
        return deepL.usage(key)
    }

    private suspend fun articleLanguage(article: ArticleEntity): String =
        dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
            .let { if (it == "unknown") aiOutputLanguage() else it }

    /**
     * Primer paso de «Contrastar» y «Contexto»: la IA lee el artículo y dice qué hay que buscar. Si contesta sin
     * búsquedas que se puedan leer, se busca por el titular.
     */
    suspend fun planSearch(article: ArticleEntity, forContrast: Boolean): AIResult<SearchPlan> {
        val language = articleLanguage(article)
        val task = AITaskType.PlanSearch(article.id, article.title, article.contentMarkdown, forContrast, aiOutputLanguage())
        return when (val res = aiConnector.executeTask(task, AIExecutionPreference.PREFER_LOCAL)) {
            is AIResult.Error -> res
            is AIResult.Success -> AIResult.Success(
                SearchPlan.parse(res.data, language) ?: SearchPlan.byHeadline(article.title, language), res.executedOn
            )
        }
    }

    /** Páginas de otros medios para «Contrastar» (no se guardan). Lanza si no hay red. */
    suspend fun findViews(article: ArticleEntity, plan: SearchPlan, excludedDomains: Set<String>): List<ArticleEntity> =
        webNewsSearch.findViews(plan.searches, article, excludedDomains)

    /** Noticias relacionadas para «Contexto» (no se guardan). Lanza si no hay red. */
    suspend fun findRelated(article: ArticleEntity, plan: SearchPlan, compact: Boolean): List<ArticleEntity> =
        webNewsSearch.findRelated(
            plan.searches, article,
            pages = if (compact) COMPACT_RELATED_PAGES else RELATED_PAGES,
            max = if (compact) COMPACT_RELATED_TOTAL else RELATED_TOTAL
        )

    suspend fun relatedNews(article: ArticleEntity, sources: List<SourceText>, compact: Boolean): AIResult<String> =
        aiConnector.executeTask(
            task = AITaskType.RelatedNews(article.id, sources, compact, outputLanguageCode = aiOutputLanguage()),
            preference = AIExecutionPreference.PREFER_LOCAL
        )

    suspend fun contrastSources(clusterId: String, sources: List<SourceText>): AIResult<String> =
        aiConnector.executeTask(
            task = AITaskType.ContrastSources(clusterId, sources, outputLanguageCode = aiOutputLanguage()),
            preference = AIExecutionPreference.PREFER_LOCAL
        )

    /**
     * Resumen combinado de una historia con varias fuentes. Solo envía titulares y entradillas
     * (nunca el texto completo) y se guarda en la caché de acciones rápidas por historia y entrada.
     */
    suspend fun summarizeStory(
        story: BriefingStory,
        sourceNameOf: (ArticleEntity) -> String
    ): AIResult<dev.cpsaul.noticias.ai.GroundedText> {
        val items = story.articles.map { article ->
            StorySourceItem(
                sourceName = sourceNameOf(article),
                title = article.title,
                lead = ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown.take(2_000))
            )
        }
        val lang = aiOutputLanguage()
        val inputHash = sha256("$lang|v2|" + items.joinToString("\n") { "${it.sourceName}|${it.title}|${it.lead}" }).take(16)
        // P0: el resumen combinado solo puede traer cifras y nombres de los titulares y entradillas enviados.
        val sources = items.flatMap { listOf(it.sourceName, it.title, it.lead) }
        val sourceLanguages = items.map { dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage("${it.title} ${it.lead}") }.distinct()
        fun ground(text: String) = dev.cpsaul.noticias.ai.GroundedText.fromLines(
            output = text,
            sources = sources,
            outputLanguage = lang,
            sourceLanguage = sourceLanguages.singleOrNull() ?: "mixed"
        )
        val cached = dao.getQuickActionCache(story.lead.id, STORY_SUMMARY_ACTION, inputHash)
        if (cached != null) {
            return AIResult.Success(ground(cached.outputResult), ExecutionTarget.LOCAL_ONNX_GEMMA)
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
        return when (result) {
            is AIResult.Success -> AIResult.Success(ground(result.data), result.executedOn)
            is AIResult.Error -> result
        }
    }

    suspend fun verifyArticle(
        article: ArticleEntity,
        config: FactCheckConfig,
        languageCode: String = "es"
    ): List<ClaimReviewEntry> = factCheckRepository.verifyArticle(article, config, languageCode)

    suspend fun factCheckCandidates(
        article: ArticleEntity,
        config: FactCheckConfig,
        query: String
    ): dev.cpsaul.noticias.data.factcheck.FactCheckCandidates = factCheckRepository.candidatesFor(article, config, query, aiOutputLanguage())

    fun imageCacheSizeBytes(): Long = imageDiskCache.sizeBytes()

    /**
     * Fotos perdidas de noticias descargadas antes de la 1.3.2 (no guardaban la dirección de la foto):
     * se mira la página de cada una, como mucho [maxPages] por vez y de las más recientes. Las que tienen
     * su foto en disco solo apuntan la dirección (si es la del feed no se conoce: quedan como están).
     * Devuelve cuántas recuperan la foto.
     */
    suspend fun recoverOldImages(maxPages: Int = OLD_IMAGE_PAGES_PER_RUN): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val candidates = dao.articlesWithoutImageUrl(OLD_IMAGE_SCAN)
            .filter { a -> a.imageLocalPath.isNullOrBlank() || !java.io.File(a.imageLocalPath).exists() }
            .take(maxPages)
        var recovered = 0
        // 1.33.0: se guardan todas al final, en una transacción: una escritura por foto rehacía la
        // Portada hasta 15 veces seguidas justo después de actualizar.
        val found = ArrayList<dev.cpsaul.noticias.data.local.ArticleImageUpdate>(candidates.size)
        for (article in candidates) {
            val lookup = fetcher.findPageImage(article.url)
            val pageImage = lookup.imageUrl
            if (pageImage == null) {
                // Página sin foto: se marca como mirada. Sin respuesta (sin red, web caída) no se marca
                // y se reintenta la próxima vez.
                if (lookup.reachable) {
                    found += dev.cpsaul.noticias.data.local.ArticleImageUpdate(article.id, "", article.imageLocalPath)
                }
                continue
            }
            val path = fetcher.downloadImage(pageImage) ?: imageDiskCache.fileForUrl(pageImage).absolutePath
            found += dev.cpsaul.noticias.data.local.ArticleImageUpdate(article.id, pageImage, path)
            if (java.io.File(path).exists()) recovered++
        }
        if (found.isNotEmpty()) dao.setArticleImages(found)
        recovered
    }

    /**
     * Vuelve a bajar la foto de una noticia cuyo archivo local ya no está (caché llena o borrada, o la
     * descarga falló al sincronizar). La ruta es fija para cada dirección, así que queda en el mismo sitio.
     * Devuelve true si el archivo vuelve a estar.
     */
    suspend fun recoverImage(imageLocalPath: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val url = dao.imageUrlForLocalPath(imageLocalPath) ?: return@withContext false
        val path = fetcher.downloadImage(url) ?: return@withContext false
        if (path != imageLocalPath) dao.updateArticleImagePathForUrl(url, path)
        true
    }

    /** Las fotos de los artículos guardados no se borran de la caché (lectura sin conexión, 1.21.0). */
    fun pinImages(paths: Set<String>) {
        imageDiskCache.pinnedPaths = paths
    }

    /**
     * Precarga de Portada (1.21.0): baja ya las fotos que falten de estas noticias, para que la
     * Portada se vea entera aunque luego no haya red. Devuelve cuántas se bajaron.
     */
    suspend fun prefetchImages(imageLocalPaths: List<String>): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val missing = imageLocalPaths
            .filter { it.isNotBlank() && !java.io.File(it).exists() }
            .distinct()
            .take(PREFETCH_IMAGES_MAX)
        var fetched = 0
        for (path in missing) {
            if (recoverImage(path)) fetched++
        }
        fetched
    }

    suspend fun clearCaches() {
        imageDiskCache.clear()
        dao.clearQuickActionCache()
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** El texto de la página tiene que ser al menos un 20 % más largo para cambiar el guardado. */
        private const val FULL_TEXT_MIN_GAIN = 1.2

        /** Al arreglar tildes rotas, el texto nuevo no puede perder más de un 20 % del guardado. */
        private const val REPAIR_MIN_LENGTH = 0.8

        /** Páginas que se releen como mucho por vez para arreglar tildes rotas. */
        const val REPAIR_PAGES_PER_RUN = 15

        /** ¿Puede faltarle texto? Las recetas ya traen su ficha y no se tocan. */
        fun needsFullText(article: ArticleEntity): Boolean =
            article.url.startsWith("http") &&
                (article.isTruncated || FeedNetworkFetcher.looksLikeExcerpt(article.contentMarkdown) ||
                    WebText.isBroken(article.contentMarkdown)) &&
                !dev.cpsaul.noticias.domain.engine.RecipeExtractor.looksLikeRecipe(article.contentMarkdown)

        /** Fotos que baja como mucho cada precarga de Portada. */
        const val PREFETCH_IMAGES_MAX = 20

        /** Fuentes seguidas sin respuesta (y ninguna con ella) para dar por hecho que no hay internet. */
        const val OFFLINE_AFTER_SILENT_FEEDS = 4

        /** Non-bookmarked articles kept on the device (newest first). */
        /** Tope total de artículos no guardados (antes 600, todas las fuentes juntas). */
        const val MAX_STORED_ARTICLES = ArticleRetention.TOTAL

        /** Recorta artículos viejos por fuente y en total; también lo usa la sincronización periódica. */
        suspend fun trimArticles(dao: NewsDao, capRows: Boolean = true) {
            // 1.13.5: todos los textos de la fila, no solo el cuerpo, antes de cualquier lectura masiva.
            if (capRows) ArticleLimits.capStoredRows(dao)
            val drop = ArticleRetention.idsToDrop(dao.getRetentionRows())
            drop.chunked(500).forEach { dao.deleteArticlesByIds(it) }
        }

        /** Páginas que se miran por vez para recuperar fotos antiguas, y cuántas noticias se revisan. */
        const val OLD_IMAGE_PAGES_PER_RUN = 15
        private const val OLD_IMAGE_SCAN = 120
    }
}

/** Bloques traducidos por DeepL, en el orden pedido, y los caracteres que se mandaron (0 si todo salió de la caché). */
data class DeepLTranslatedBlocks(val texts: List<String>, val charsSent: Int)
