package dev.cpsaul.noticias.data.factcheck

import android.content.Context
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
     * Verificaciones para «Contrastar» (2.10.0), a demanda: las que salen al buscar [query] en las webs de los
     * verificadores, lo último de sus feeds y Google Fact Check si hay clave. No se filtran: van todas las que
     * caben, las más parecidas primero, y la IA dice cuáles comprueban algo del artículo.
     */
    suspend fun candidatesFor(
        article: ArticleEntity,
        config: FactCheckConfig,
        query: String,
        languageCode: String = "es",
        nowMillis: Long = System.currentTimeMillis()
    ): FactCheckCandidates = coroutineScope {
        val language = queryLanguage(article, languageCode)
        val feeds = async {
            attempt { openFeedSyncClient.fetchRecentClaims(maxItemsPerFeed = RECHECK_ITEMS_PER_FEED, maxHtmlFetchesPerFeed = RECHECK_PAGES_PER_FEED) }
        }
        val sites = async { attempt { verifierWebSearch.find(query, language, nowMillis) } }
        val useGoogle = config.googleFactCheckEnabled && config.googleFactCheckApiKey.isNotBlank()
        val google = async {
            if (useGoogle) attempt { googleFactCheckClient.searchClaims(query, config.googleFactCheckApiKey, language) } else Result.success(emptyList())
        }
        val fresh = feeds.await().getOrDefault(emptyList())
        val searched = sites.await()
        val found = searched.getOrDefault(emptyList()) + google.await().getOrDefault(emptyList())
        if (found.isNotEmpty() || fresh.isNotEmpty()) {
            dao.upsertClaimReviews(found + fresh)
            dao.trimOldestClaimReviews(MAX_TOTAL_CLAIM_REVIEWS)
        }
        val rest = ClaimReviewMatcher.closestFirst(
            "${article.title}\n${article.contentMarkdown}",
            (fresh + dao.getAllClaimReviews()).map { it.toDomain() }
        )
        FactCheckCandidates(
            claims = (found.map { it.toDomain() } + rest).distinctBy { it.reviewUrl }.take(MAX_CANDIDATES),
            reached = fresh.isNotEmpty() || (searched.isSuccess && VerifierWebSearch.sitesFor(language).isNotEmpty())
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

        /** Verificaciones que se mandan a la IA en «Contrastar». */
        const val MAX_CANDIDATES = 12
        val LEGACY_SEED_URLS = listOf(
            "https://fullfact.org/health/hot-water-virus-claim/",
            "https://datacommons.org/factcheck/renewable-grid-blackout-myth",
            "https://fullfact.org/online/ai-watermark-law-eu/",
            "https://datacommons.org/factcheck/5g-weather-satellites-interference"
        )
    }
}

/** Verificaciones que se mandan a la IA; [reached] es false si no se pudo leer a ningún verificador ahora. */
data class FactCheckCandidates(val claims: List<ClaimReviewEntry>, val reached: Boolean)
