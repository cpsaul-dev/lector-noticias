package dev.cpsaul.noticias.data.factcheck

import android.content.Context
import dev.cpsaul.noticias.ai.TopicTimelineBuilder
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ClaimReviewEntity
import dev.cpsaul.noticias.data.local.FactCheckConfig
import dev.cpsaul.noticias.data.local.NewsDao
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.ClaimReviewMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Orquestador Local-First de Verificación de Noticias:
 * 1. Mantiene un catálogo local Schema.org ClaimReview en Room (semilla embebida + sincronización de dumps Data Commons).
 * 2. Cruza artículos 100% offline con ClaimReviewMatcher.
 * 3. Si el usuario habilita Full Fact API o Google Fact Check Tools API, consulta en línea y cachea resultados en Room.
 */
class FactCheckRepository(
    private val dao: NewsDao,
    private val dumpClient: ClaimReviewDumpClient = ClaimReviewDumpClient(),
    private val googleFactCheckClient: GoogleFactCheckApiClient = GoogleFactCheckApiClient(),
    private val openFeedSyncClient: OpenFactCheckFeedSyncClient = OpenFactCheckFeedSyncClient(),
    private val verifierWebSearch: VerifierWebSearch = VerifierWebSearch()
) {
    fun observeCatalog(): Flow<List<ClaimReviewEntity>> = dao.observeClaimReviews()

    suspend fun purgeLegacySeedClaims() {
        dao.deleteClaimReviewsByUrls(LEGACY_SEED_URLS)
    }

    suspend fun ensureSeedCatalogLoaded(context: Context) = withContext(Dispatchers.IO) {
        purgeLegacySeedClaims()
        if (dao.getClaimReviewCount() > 0) return@withContext
        val seedJson = runCatching {
            context.assets.open(SEED_ASSET_PATH).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return@withContext
        val entries = ClaimReviewJsonLdParser.parse(seedJson, sourceProvider = "ClaimReview / Data Commons")
            .filterNot { it.reviewUrl in LEGACY_SEED_URLS }
        if (entries.isNotEmpty()) {
            dao.upsertClaimReviews(entries)
        }
    }

    /**
     * Sincroniza verificaciones recientes desde feeds abiertos IFCN (Full Fact, Maldita.es,
     * Newtral y Chequeado) extrayendo Schema.org ClaimReview JSON-LD sin claves API.
     */
    suspend fun syncOpenFactCheckFeeds(maxItemsPerFeed: Int = MAX_ITEMS_PER_FEED): Int {
        val fetched = runCatching {
            openFeedSyncClient.fetchRecentClaims(maxItemsPerFeed = maxItemsPerFeed)
        }.getOrDefault(emptyList())
        if (fetched.isNotEmpty()) {
            dao.upsertClaimReviews(fetched)
            dao.trimOldestClaimReviews(MAX_TOTAL_CLAIM_REVIEWS)
        }
        return fetched.size
    }

    suspend fun syncRemoteDump(dumpUrl: String): Int {
        if (dumpUrl.isBlank()) return 0
        val downloaded = runCatching { dumpClient.fetchDump(dumpUrl) }.getOrDefault(emptyList())
        if (downloaded.isNotEmpty()) {
            dao.upsertClaimReviews(downloaded)
            dao.trimOldestClaimReviews(MAX_TOTAL_CLAIM_REVIEWS)
        }
        return downloaded.size
    }

    suspend fun verifyArticle(
        article: ArticleEntity,
        config: FactCheckConfig,
        languageCode: String = "es"
    ): List<ClaimReviewEntry> {
        val searchText = "${article.title}\n${article.contentMarkdown.take(2_500)}"
        val remoteFetched = mutableListOf<ClaimReviewEntity>()

        if (config.offlineCatalogEnabled && dao.getClaimReviewCount() <= SEED_ONLY_THRESHOLD) {
            syncOpenFactCheckFeeds(maxItemsPerFeed = 4)
        }

        if (config.googleFactCheckEnabled && config.googleFactCheckApiKey.isNotBlank()) {
            val googleMatches = runCatching {
                googleFactCheckClient.searchClaims(
                    query = article.title,
                    apiKey = config.googleFactCheckApiKey,
                    languageCode = queryLanguage(article, languageCode)
                )
            }.getOrDefault(emptyList())
            remoteFetched += googleMatches
        }

        if (remoteFetched.isNotEmpty()) {
            dao.upsertClaimReviews(remoteFetched)
        }

        val offlineCatalog = if (config.offlineCatalogEnabled) {
            dao.getAllClaimReviews().map { it.toDomain() }
        } else {
            emptyList()
        }

        // Las APIs remotas buscan por el titular y devuelven cualquier verificación que comparta
        // palabras sueltas (p. ej. solo el nombre de un político): pasan por el mismo filtro.
        val remoteMatched = ClaimReviewMatcher.findMatchingClaims(searchText, remoteFetched.map { it.toDomain() })
        val offlineMatched = ClaimReviewMatcher.findMatchingClaims(searchText, offlineCatalog)
        return (remoteMatched + offlineMatched).distinctBy { it.id }
    }

    /**
     * Verificadores de «Contrastar», a demanda: vuelve a leer ahora los feeds de los verificadores, busca el
     * tema en sus webs (2.9.0, también en alemán) y en Google Fact Check si hay clave, guarda lo nuevo y cruza el artículo con todo. Sin IA: el
     * emparejamiento es el mismo filtro estricto de siempre, y cada resultado lleva la frase del
     * artículo con la que se emparejó.
     */
    suspend fun recheckArticle(
        article: ArticleEntity,
        config: FactCheckConfig,
        languageCode: String = "es",
        nowMillis: Long = System.currentTimeMillis()
    ): FactCheckRecheck = coroutineScope {
        val language = queryLanguage(article, languageCode)
        val feeds = async {
            attempt { openFeedSyncClient.fetchRecentClaims(maxItemsPerFeed = RECHECK_ITEMS_PER_FEED, maxHtmlFetchesPerFeed = RECHECK_PAGES_PER_FEED) }
        }
        val sites = async { attempt { verifierWebSearch.find(TopicTimelineBuilder.topicTerms(article), language, nowMillis) } }
        val fresh = feeds.await()
        val searched = sites.await()
        val freshClaims = fresh.getOrDefault(emptyList()) + searched.getOrDefault(emptyList())
        if (freshClaims.isNotEmpty()) {
            dao.upsertClaimReviews(freshClaims)
            dao.trimOldestClaimReviews(MAX_TOTAL_CLAIM_REVIEWS)
        }
        val useGoogle = config.googleFactCheckEnabled && config.googleFactCheckApiKey.isNotBlank()
        val googleClaims = if (useGoogle) {
            runCatching { googleFactCheckClient.searchClaims(article.title, config.googleFactCheckApiKey, language) }
                .getOrDefault(emptyList())
                .also { if (it.isNotEmpty()) dao.upsertClaimReviews(it) }
        } else {
            emptyList()
        }
        val catalog = (freshClaims + googleClaims + dao.getAllClaimReviews()).distinctBy { it.id }.map { it.toDomain() }
        val text = "${article.title}\n${article.contentMarkdown}"
        val matches = ClaimReviewMatcher.findMatchingClaims(text, catalog).map { entry ->
            FactCheckMatch(entry, ClaimReviewMatcher.bestMatchingSentence(entry.claimText, text))
        }
        // Solo se nombra a quien se pudo preguntar de verdad.
        val feedsRead = fresh.getOrDefault(emptyList()).isNotEmpty()
        FactCheckRecheck(
            matches = matches,
            consulted = (
                (if (feedsRead) OpenFactCheckFeedSyncClient.DEFAULT_SOURCES.map { it.name } else emptyList()) +
                    (if (searched.isSuccess) VerifierWebSearch.sitesFor(language).map { it.name } else emptyList()) +
                    listOfNotNull("Google Fact Check".takeIf { useGoogle })
                ).distinct(),
            checkedAtMillis = nowMillis,
            feedsReached = feedsRead || (searched.isSuccess && VerifierWebSearch.sitesFor(language).isNotEmpty())
        )
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun ClaimReviewEntity.toDomain(): ClaimReviewEntry = ClaimReviewEntry(
        id = id,
        claimText = claimText,
        ratingLabel = ratingLabel,
        publisherName = publisherName,
        reviewUrl = reviewUrl,
        sourceProvider = sourceProvider,
        publishedDate = publishedDate
    )

    companion object {
        /**
         * 1.22.0 (arreglo): Google Fact Check filtra por idioma y la búsqueda es el titular, así que el
         * idioma tiene que ser el del artículo, no el de la app. Antes, con la app en español, un titular
         * alemán se buscaba solo entre verificaciones en español y nunca salía nada.
         */
        fun queryLanguage(article: ArticleEntity, appLanguage: String): String {
            val detected = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
                .detectLanguage("${article.title}\n${article.contentMarkdown.take(2_000)}")
            return if (detected.length == 2) detected else appLanguage
        }

        private const val SEED_ASSET_PATH = "factcheck/claim_review_seed.json"
        private const val SEED_ONLY_THRESHOLD = 0
        const val MAX_ITEMS_PER_FEED = 200
        const val MAX_TOTAL_CLAIM_REVIEWS = 800
        const val RECHECK_ITEMS_PER_FEED = 30
        const val RECHECK_PAGES_PER_FEED = 6
        val LEGACY_SEED_URLS = listOf(
            "https://fullfact.org/health/hot-water-virus-claim/",
            "https://datacommons.org/factcheck/renewable-grid-blackout-myth",
            "https://fullfact.org/online/ai-watermark-law-eu/",
            "https://datacommons.org/factcheck/5g-weather-satellites-interference"
        )
    }
}

/** Una verificación que coincide con el artículo y la frase del artículo que más se le parece. */
data class FactCheckMatch(
    val entry: ClaimReviewEntry,
    val articleSentence: String?
) {
    /** Veredicto solo si viene de ClaimReview; si no, es una «verificación relacionada». */
    val verdict: String?
        get() = entry.ratingLabel.trim().takeIf { it.isNotBlank() && it !in NO_VERDICT_LABELS }

    companion object {
        val NO_VERDICT_LABELS = setOf("Verificado", "Verificación publicada")
    }
}

/** Resultado de recontrastar: qué se encontró, a quién se consultó y cuándo. */
data class FactCheckRecheck(
    val matches: List<FactCheckMatch>,
    val consulted: List<String>,
    val checkedAtMillis: Long,
    /** false si no se pudo leer ningún verificador ahora (sin red): se usó solo lo ya guardado. */
    val feedsReached: Boolean
)
