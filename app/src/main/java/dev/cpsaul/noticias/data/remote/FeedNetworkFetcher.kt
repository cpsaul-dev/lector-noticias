package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.domain.engine.ArticlePage
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import dev.cpsaul.noticias.domain.engine.RecipeExtractor
import dev.cpsaul.noticias.domain.engine.RecipeFeeds
import dev.cpsaul.noticias.domain.engine.RecipeLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class FeedSyncResult(
    val feed: FeedEntity,
    val newArticles: List<ArticleEntity>,
    val error: String? = null,
    /**
     * Ids del feed (sin el de la fuente) de lo que el medio pone arriba, en orden: vacío si el orden
     * del feed no es editorial; null si esta vez no se leyó el feed (sin cambios o error). 1.31.0.
     */
    val editorialTopItemIds: List<String>? = null
)

sealed interface DiscoveredFeedResult {
    data class Found(
        val feedUrl: String,
        val feedTitle: String,
        val parsedFeed: ParsedFeed
    ) : DiscoveredFeedResult

    data class NotFound(val reason: String) : DiscoveredFeedResult
}

/**
 * Pipeline de ingesta de red: normalización de URLs, autodetección RSS/Atom/JSON Feed desde páginas web,
 * extracción Readability-Markdown y caché LRU de imágenes en disco.
 */
class FeedNetworkFetcher(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val imageDiskCache: ImageDiskCache? = null,
    private val recipeLabels: RecipeLabels = RecipeLabels()
) {
    /**
     * Normaliza una URL o dominio escrito por el usuario (ej. `elpais.com` -> `https://elpais.com`)
     * y autodetecta el feed RSS/Atom/JSON si apunta a una página HTML.
     */
    suspend fun discoverFeed(rawInput: String): DiscoveredFeedResult = withContext(Dispatchers.IO) {
        val normalized = normalizeInputUrl(rawInput)
            ?: return@withContext DiscoveredFeedResult.NotFound("URL no válida")

        val initial = downloadWithFinalUrl(normalized)
            ?: return@withContext DiscoveredFeedResult.NotFound("No se pudo conectar con $normalized")

        if (FeedParser.isLikelyFeedContent(initial.body)) {
            val parsed = runCatching { FeedParser.parse(initial.body, fallbackFeedTitle = hostLabel(initial.finalUrl)) }
                .getOrNull()
            if (parsed != null && parsed.items.isNotEmpty()) {
                return@withContext DiscoveredFeedResult.Found(initial.finalUrl, parsed.title, parsed)
            }
        }

        // Autodetección desde <link rel="alternate" type="application/rss+xml|atom+xml|feed+json">
        val discoveredLinks = FeedParser.discoverFeedLinksFromHtml(initial.body, initial.finalUrl)
        val commonFallbacks = buildCommonFeedCandidates(initial.finalUrl)
        val candidates = (discoveredLinks + commonFallbacks).distinct().take(6)

        for (candidate in candidates) {
            val resp = downloadWithFinalUrl(candidate) ?: continue
            if (!FeedParser.isLikelyFeedContent(resp.body)) continue
            val parsed = runCatching { FeedParser.parse(resp.body, fallbackFeedTitle = hostLabel(resp.finalUrl)) }
                .getOrNull()
            if (parsed != null && parsed.items.isNotEmpty()) {
                return@withContext DiscoveredFeedResult.Found(resp.finalUrl, parsed.title, parsed)
            }
        }

        DiscoveredFeedResult.NotFound("No se encontró ningún feed RSS/Atom en $normalized")
    }

    suspend fun fetchFeed(
        feed: FeedEntity,
        existingArticleIds: Set<String>,
        fetchFullHtmlIfShort: Boolean = true,
        maxItemsPerSync: Int = 25,
        nowMs: Long = System.currentTimeMillis(),
        ignoreBackoff: Boolean = false
    ): FeedSyncResult = withContext(Dispatchers.IO) {
        if (feed.backoffUntil > nowMs && !ignoreBackoff) {
            return@withContext FeedSyncResult(feed, emptyList(), null)
        }
        try {
            val response = downloadConditional(feed.url, feed.etag, feed.lastModified)
                ?: return@withContext backoffResult(feed, nowMs, NO_RESPONSE)

            if (response.notModified) {
                return@withContext FeedSyncResult(
                    feed = feed.copy(
                        lastSyncedAt = nowMs,
                        etag = response.etag ?: feed.etag,
                        lastModified = response.lastModified ?: feed.lastModified,
                        consecutiveFailures = 0,
                        backoffUntil = 0L
                    ),
                    newArticles = emptyList()
                )
            }

            if (response.httpCode == 429 || response.httpCode >= 500) {
                return@withContext backoffResult(feed, nowMs, "HTTP ${response.httpCode}")
            }

            val body = response.body
                ?: return@withContext backoffResult(feed, nowMs, "HTTP ${response.httpCode}")

            val effectiveFeedUrl: String
            val parsed: ParsedFeed
            if (FeedParser.isLikelyFeedContent(body)) {
                effectiveFeedUrl = feed.url
                parsed = FeedParser.parse(body, fallbackFeedTitle = feed.title)
            } else {
                when (val discovered = discoverFeed(feed.url)) {
                    is DiscoveredFeedResult.Found -> {
                        effectiveFeedUrl = discovered.feedUrl
                        parsed = discovered.parsedFeed
                    }
                    is DiscoveredFeedResult.NotFound -> {
                        return@withContext backoffResult(feed, nowMs, discovered.reason)
                    }
                }
            }

            val skipSport = AustriaFeedPolicy.isAustrian(feed)
            val keptItems = parsed.items.filterNot { skipSport && AustriaFeedPolicy.isSport(it) }
            val editorialTop = dev.cpsaul.noticias.domain.engine.FeedProminence.editorialTop(keptItems)
            val allFresh = keptItems
                .filterNot { it.id in existingArticleIds }
            val freshItems = allFresh.take(maxItemsPerSync)

            // Recetas: se baja la página de cada una para sacar la ficha (ingredientes y pasos).
            val recipeFeed = RecipeFeeds.isRecipeFeed(feed.category, feed.url, FeedCatalog.recipeSourceUrls)
            val onlyRecipes = FeedCatalog.onlyRecipes(feed.url)
            // Las páginas de recetas se bajan con tope de número y de tiempo por fuente: sin él,
            // 25 páginas lentas dejaban la sincronización (y la app) cargando minutos (1.3.0).
            val recipeDeadline = System.nanoTime() + RECIPE_PAGE_BUDGET_MS * 1_000_000L
            var recipePages = 0
            // Más novedades de las que caben: las demás llegan en la próxima (sin guardar el ETag,
            // el feed no puede contestar «sin cambios» y dejarlas fuera para siempre).
            var deferred = allFresh.size > freshItems.size
            var imagePageFetches = 0
            // Textos del feed que parecen un extracto (1.42.0): se bajan sus páginas con tope de tiempo.
            // Las que no quepan se completan al abrir el artículo (ver [fetchFullText]).
            val excerptDeadline = System.nanoTime() + EXCERPT_PAGE_BUDGET_MS * 1_000_000L
            val articles = freshItems.mapNotNull { item ->
                if (onlyRecipes && item.id in notRecipeIds) return@mapNotNull null
                var markdown = ReadabilityMarkdownExtractor.htmlToMarkdown(item.contentHtml)
                var truncated = false
                val canDownload = fetchFullHtmlIfShort && item.url.startsWith("http")
                var fullHtml: String? = null
                val excerpt = !recipeFeed && markdown.length >= 240 && looksLikeExcerpt(markdown)
                val readExcerptPage = excerpt && System.nanoTime() < excerptDeadline
                if (canDownload && (markdown.length < 240 || recipeFeed || readExcerptPage)) {
                    if (recipeFeed) {
                        if (recipePages >= MAX_RECIPE_PAGES_PER_SYNC || System.nanoTime() > recipeDeadline) {
                            // Sin tiempo para la ficha: la receta espera a la próxima sincronización.
                            deferred = true
                            return@mapNotNull null
                        }
                        recipePages++
                    }
                    fullHtml = downloadText(item.url, pageClient)
                }
                if (!fullHtml.isNullOrBlank() && (markdown.length < 240 || readExcerptPage)) {
                    val page = ArticlePage.extract(fullHtml)
                    val samePiece = !excerpt || ArticlePage.covers(page.markdown, markdown)
                    if (page.markdown.length > markdown.length && samePiece) {
                        markdown = page.markdown
                    }
                    if (looksPaywalledOrTruncated(fullHtml, page, markdown) || (!samePiece && endsCut(markdown))) {
                        truncated = true
                    }
                } else if (excerpt) {
                    // Sin su página no se sabe si el feed lo trae todo: solo se marca si acaba cortado.
                    truncated = endsCut(markdown)
                } else if (canDownload && markdown.length < 240) {
                    truncated = true
                } else if (!canDownload && markdown.length < 180) {
                    truncated = true
                }
                val recipe = fullHtml?.let { RecipeExtractor.extract(it) }
                    ?: RecipeExtractor.extract(item.contentHtml)
                if (onlyRecipes && recipe == null && !RecipeExtractor.looksLikeRecipe(markdown)) {
                    if (fullHtml != null) notRecipeIds += item.id
                    return@mapNotNull null
                }
                if (recipe != null) {
                    markdown = RecipeExtractor.withArticle(recipe, markdown, recipeLabels)
                    truncated = false
                }
                // Foto: la del feed, la de la receta o, si no hay, la de portada de la página.
                val imageUrl = item.imageUrl
                    ?: ImageUrls.normalize(recipe?.imageUrl, item.url)
                    ?: fullHtml?.let { ImageUrls.pageImage(it, item.url) }
                    ?: if (canDownload && fullHtml == null && imagePageFetches < MAX_IMAGE_PAGE_FETCHES) {
                        // El feed no trae foto y el texto era largo (no se bajó la página): se mira la
                        // portada de la noticia, con tope por fuente para no alargar la sincronización.
                        imagePageFetches++
                        downloadText(item.url, pageClient)?.let { ImageUrls.pageImage(it, item.url) }
                    } else {
                        null
                    }
                // Si la descarga falla ahora, la ruta se guarda igual (es fija para cada dirección):
                // la pantalla la vuelve a pedir al mostrarla, y la noticia no se queda sin foto.
                val localImage = imageUrl?.let { downloadImageToCache(it) ?: imageDiskCache?.fileForUrl(it)?.absolutePath }
                ArticleEntity(
                    id = item.id,
                    feedId = feed.id,
                    title = item.title,
                    author = item.author,
                    contentMarkdown = markdown.ifBlank { item.title }.take(MAX_MARKDOWN_CHARS),
                    url = item.url,
                    imageLocalPath = localImage,
                    publishedAt = item.publishedAt,
                    isTruncated = truncated,
                    imageUrl = imageUrl
                )
            }
            FeedSyncResult(
                feed = feed.copy(
                    url = effectiveFeedUrl,
                    title = feed.title.ifBlank { parsed.title },
                    lastSyncedAt = nowMs,
                    // Con recetas pendientes no se guarda la validación: la próxima vez el feed
                    // no puede contestar «sin cambios» y saltárselas.
                    etag = if (deferred) feed.etag else response.etag ?: feed.etag,
                    lastModified = if (deferred) feed.lastModified else response.lastModified ?: feed.lastModified,
                    consecutiveFailures = 0,
                    backoffUntil = 0L
                ),
                newArticles = articles,
                editorialTopItemIds = editorialTop
            )
        } catch (e: Exception) {
            backoffResult(feed, nowMs, e.message ?: e::class.java.simpleName)
        }
    }

    private fun backoffResult(feed: FeedEntity, nowMs: Long, error: String): FeedSyncResult {
        val failures = feed.consecutiveFailures + 1
        val delayMs = minOf(MAX_BACKOFF_MS, BASE_BACKOFF_MS * (1L shl minOf(failures - 1, 8)))
        return FeedSyncResult(
            feed = feed.copy(
                consecutiveFailures = failures,
                backoffUntil = nowMs + delayMs
            ),
            newArticles = emptyList(),
            error = error
        )
    }

    /** Artículo completo sacado de su página: [text] y si aun así el medio solo enseña una parte. */
    data class FullText(val text: String, val truncated: Boolean)

    /**
     * Baja la página del artículo y saca su texto entero (1.42.0). Se usa al abrir uno que llegó
     * cortado. Null si la página no contesta.
     */
    fun fetchFullText(pageUrl: String): FullText? {
        if (!pageUrl.startsWith("http")) return null
        val html = downloadText(pageUrl, pageClient)?.takeIf { it.isNotBlank() } ?: return null
        val page = ArticlePage.extract(html)
        return FullText(page.markdown.take(MAX_MARKDOWN_CHARS), looksPaywalledOrTruncated(html, page, page.markdown))
    }

    private fun looksPaywalledOrTruncated(html: String, page: ArticlePage, markdown: String): Boolean {
        if (page.subscribersOnly && markdown.length < EXCERPT_CHARS) return true
        if (markdown.length >= 900) return false
        val lower = html.lowercase()
        return PAYWALL_MARKERS.any { it in lower } || markdown.length < 240
    }

    private data class DownloadedPage(val finalUrl: String, val body: String)

    private data class ConditionalResponse(
        val httpCode: Int,
        val notModified: Boolean,
        val finalUrl: String,
        val body: String?,
        val etag: String?,
        val lastModified: String?
    )

    private fun downloadConditional(
        url: String,
        etag: String?,
        lastModified: String?
    ): ConditionalResponse? = runCatching {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/rss+xml, application/atom+xml, application/feed+json, application/xml, text/xml, text/html, */*")
        if (!etag.isNullOrBlank()) builder.header("If-None-Match", etag)
        if (!lastModified.isNullOrBlank()) builder.header("If-Modified-Since", lastModified)
        httpClient.newCall(builder.build()).execute().use { res ->
            if (res.code == 304) {
                return@use ConditionalResponse(
                    httpCode = 304,
                    notModified = true,
                    finalUrl = res.request.url.toString(),
                    body = null,
                    etag = res.header("ETag") ?: etag,
                    lastModified = res.header("Last-Modified") ?: lastModified
                )
            }
            val body = if (res.isSuccessful) readLimitedText(res.body) else null
            ConditionalResponse(
                httpCode = res.code,
                notModified = false,
                finalUrl = res.request.url.toString(),
                body = body?.takeIf { it.isNotBlank() },
                etag = res.header("ETag"),
                lastModified = res.header("Last-Modified")
            )
        }
    }.getOrNull()

    private fun downloadWithFinalUrl(url: String): DownloadedPage? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/rss+xml, application/atom+xml, application/feed+json, application/xml, text/xml, text/html, */*")
            .build()
        httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = readLimitedText(res.body)
            if (body.isBlank()) null else DownloadedPage(res.request.url.toString(), body)
        }
    }.getOrNull()

    /** Para páginas de artículos: tiempos más cortos, que una web lenta no frene toda la sincronización. */
    private val pageClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun downloadText(url: String, client: OkHttpClient = httpClient): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(req).execute().use { res ->
            if (res.isSuccessful) readLimitedText(res.body) else null
        }
    }.getOrNull()

    private fun readLimitedText(body: okhttp3.ResponseBody): String {
        val source = body.source()
        source.request(MAX_TEXT_BYTES.toLong() + 1L)
        val buffer = source.buffer
        val bytesToRead = minOf(buffer.size, MAX_TEXT_BYTES.toLong()).toInt()
        return buffer.readByteArray(bytesToRead.toLong()).toString(Charsets.UTF_8)
    }

    /**
     * «Comprobar la página original» (1.22.0): pide la página del artículo y devuelve el código, la
     * dirección final tras redirecciones y el HTML (solo si respondió bien). Null = sin respuesta.
     */
    fun fetchPageForCheck(pageUrl: String): dev.cpsaul.noticias.domain.engine.RawPage? {
        if (!pageUrl.startsWith("http")) return null
        return runCatching {
            val req = Request.Builder().url(pageUrl).header("User-Agent", USER_AGENT).build()
            pageClient.newCall(req).execute().use { res ->
                dev.cpsaul.noticias.domain.engine.RawPage(
                    statusCode = res.code,
                    finalUrl = res.request.url.toString(),
                    html = if (res.isSuccessful) readLimitedText(res.body) else null
                )
            }
        }.getOrNull()
    }

    /** Resultado de mirar la página: si respondió y la foto de portada (`og:image`…) si la tiene. */
    data class PageImageLookup(val reachable: Boolean, val imageUrl: String?)

    fun findPageImage(pageUrl: String): PageImageLookup {
        if (!pageUrl.startsWith("http")) return PageImageLookup(reachable = true, imageUrl = null)
        // Sin respuesta (sin red, tiempo agotado) = no alcanzable; una respuesta, aunque sea 404, sí.
        return runCatching {
            val req = Request.Builder().url(pageUrl).header("User-Agent", USER_AGENT).build()
            pageClient.newCall(req).execute().use { res ->
                val html = if (res.isSuccessful) readLimitedText(res.body) else null
                PageImageLookup(reachable = true, imageUrl = html?.let { ImageUrls.pageImage(it, pageUrl) })
            }
        }.getOrElse { PageImageLookup(reachable = false, imageUrl = null) }
    }

    /** Vuelve a bajar una foto ya conocida (el archivo se borró al limpiar la caché o por falta de sitio). */
    fun downloadImage(imageUrl: String): String? = downloadImageToCache(imageUrl)

    private fun downloadImageToCache(imageUrl: String): String? {
        val cache = imageDiskCache ?: return null
        cache.get(imageUrl)?.let { return it.absolutePath }
        return runCatching {
            val req = Request.Builder().url(imageUrl).header("User-Agent", USER_AGENT).build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                // Check the size before reading: bytes() would load any size into memory.
                if (res.body.contentLength() > MAX_IMAGE_BYTES) return@use null
                val source = res.body.source()
                if (source.request(MAX_IMAGE_BYTES.toLong() + 1L)) return@use null
                val bytes = source.buffer.readByteArray()
                cache.put(imageUrl, bytes)
            }
        }.getOrNull()
    }

    private fun buildCommonFeedCandidates(pageUrl: String): List<String> {
        val parsed = pageUrl.toHttpUrlOrNull() ?: return emptyList()
        val origin = "${parsed.scheme}://${parsed.host}" + if (parsed.port != 80 && parsed.port != 443) ":${parsed.port}" else ""
        return listOf("$origin/feed", "$origin/rss.xml", "$origin/feed.xml", "$origin/atom.xml", "$origin/rss")
    }

    private fun hostLabel(url: String): String =
        url.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: url

    /** Corta lo que se esté bajando (1.34.0): al irse la red no se espera a cada tiempo límite. */
    fun cancelPending() = httpClient.dispatcher.cancelAll()

    companion object {
        /** El servidor no contestó nada (sin red o caído), distinto de una respuesta de error. */
        const val NO_RESPONSE = "Sin respuesta de red"
        private const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024

        /** Páginas que se bajan por fuente y sincronización solo para buscar la foto de portada. */
        private const val MAX_IMAGE_PAGE_FETCHES = 6
        private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
        /** Longest article body stored; longer extractions are page boilerplate, not the story. */
        const val MAX_MARKDOWN_CHARS = 40_000

        /** Un texto de feed más corto que esto puede ser solo la entradilla o los primeros párrafos. */
        const val EXCERPT_CHARS = 1_500

        /** Tiempo total por fuente y sincronización para bajar las páginas de los extractos. */
        const val EXCERPT_PAGE_BUDGET_MS = 20_000L

        private val cutEnding = Regex(
            """(\.\.\.|…|\[…]|\[\.\.\.]|seguir leyendo|leer m[aá]s|sigue leyendo|read more|continue reading|weiterlesen|mehr lesen)\W*$""",
            RegexOption.IGNORE_CASE
        )

        /** El texto acaba en «…», «Seguir leyendo», «Weiterlesen»… */
        fun endsCut(markdown: String): Boolean = cutEnding.containsMatchIn(markdown.trimEnd().takeLast(80))

        /** ¿Puede faltarle texto a lo que trae el feed? */
        fun looksLikeExcerpt(markdown: String): Boolean = markdown.length < EXCERPT_CHARS || endsCut(markdown)

        private const val BASE_BACKOFF_MS = 60_000L
        private const val MAX_BACKOFF_MS = 24 * 60 * 60_000L
        private val PAYWALL_MARKERS = listOf(
            "subscribe to continue",
            "suscríbete para seguir",
            "solo para suscriptores",
            "member-only",
            "paywall",
            "weiterlesen mit abo"
        )

        fun normalizeInputUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return withScheme.toHttpUrlOrNull()?.toString()
        }

        /** Páginas bajadas como máximo por fuente de recetas y sincronización, y tiempo total. */
        const val MAX_RECIPE_PAGES_PER_SYNC = 8
        const val RECIPE_PAGE_BUDGET_MS = 30_000L

        /** Artículos sin receta de las fuentes de «solo recetas»: no se vuelven a bajar. */
        private val notRecipeIds: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // Tope total por petición: una respuesta que llega a gotas no puede colgar la sincronización.
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/** Textos de la ficha de receta en el idioma de la app. */
fun recipeLabelsFrom(context: android.content.Context): RecipeLabels = RecipeLabels(
    ingredients = context.getString(dev.cpsaul.noticias.R.string.recipe_ingredients),
    steps = context.getString(dev.cpsaul.noticias.R.string.recipe_steps),
    servings = context.getString(dev.cpsaul.noticias.R.string.recipe_servings),
    minutes = context.getString(dev.cpsaul.noticias.R.string.recipe_minutes),
    hours = context.getString(dev.cpsaul.noticias.R.string.recipe_hours),
    hoursMinutes = context.getString(dev.cpsaul.noticias.R.string.recipe_hours_minutes),
    fromArticle = context.getString(dev.cpsaul.noticias.R.string.recipe_from_article)
)
