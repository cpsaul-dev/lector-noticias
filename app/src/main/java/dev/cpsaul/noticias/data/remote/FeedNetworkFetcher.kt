package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class FeedSyncResult(
    val feed: FeedEntity,
    val newArticles: List<ArticleEntity>,
    val error: String? = null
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
    private val imageDiskCache: ImageDiskCache? = null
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
        maxItemsPerSync: Int = 25
    ): FeedSyncResult = withContext(Dispatchers.IO) {
        try {
            val response = downloadWithFinalUrl(feed.url)
                ?: return@withContext FeedSyncResult(feed, emptyList(), "Sin respuesta de red")

            val effectiveFeedUrl: String
            val parsed: ParsedFeed
            if (FeedParser.isLikelyFeedContent(response.body)) {
                effectiveFeedUrl = feed.url
                parsed = FeedParser.parse(response.body, fallbackFeedTitle = feed.title)
            } else {
                when (val discovered = discoverFeed(feed.url)) {
                    is DiscoveredFeedResult.Found -> {
                        effectiveFeedUrl = discovered.feedUrl
                        parsed = discovered.parsedFeed
                    }
                    is DiscoveredFeedResult.NotFound -> {
                        return@withContext FeedSyncResult(feed, emptyList(), discovered.reason)
                    }
                }
            }

            val freshItems = parsed.items
                .filterNot { it.id in existingArticleIds }
                .take(maxItemsPerSync)

            val articles = freshItems.map { item ->
                var markdown = ReadabilityMarkdownExtractor.htmlToMarkdown(item.contentHtml)
                if (fetchFullHtmlIfShort && markdown.length < 240 && item.url.startsWith("http")) {
                    val fullHtml = downloadText(item.url)
                    if (!fullHtml.isNullOrBlank()) {
                        val extracted = ReadabilityMarkdownExtractor.htmlToMarkdown(fullHtml)
                        if (extracted.length > markdown.length) {
                            markdown = extracted
                        }
                    }
                }
                val localImage = item.imageUrl?.let { downloadImageToCache(it) }
                ArticleEntity(
                    id = item.id,
                    feedId = feed.id,
                    title = item.title,
                    author = item.author,
                    contentMarkdown = markdown.ifBlank { item.title },
                    url = item.url,
                    imageLocalPath = localImage,
                    publishedAt = item.publishedAt
                )
            }
            FeedSyncResult(
                feed = feed.copy(
                    url = effectiveFeedUrl,
                    title = feed.title.ifBlank { parsed.title },
                    lastSyncedAt = System.currentTimeMillis()
                ),
                newArticles = articles
            )
        } catch (e: Exception) {
            FeedSyncResult(feed, emptyList(), e.message ?: e::class.java.simpleName)
        }
    }

    private data class DownloadedPage(val finalUrl: String, val body: String)

    private fun downloadWithFinalUrl(url: String): DownloadedPage? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/rss+xml, application/atom+xml, application/feed+json, application/xml, text/xml, text/html, */*")
            .build()
        httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = res.body.string()
            if (body.isBlank()) null else DownloadedPage(res.request.url.toString(), body)
        }
    }.getOrNull()

    private fun downloadText(url: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        httpClient.newCall(req).execute().use { res ->
            if (res.isSuccessful) res.body.string() else null
        }
    }.getOrNull()

    private fun downloadImageToCache(imageUrl: String): String? {
        val cache = imageDiskCache ?: return null
        cache.get(imageUrl)?.let { return it.absolutePath }
        return runCatching {
            val req = Request.Builder().url(imageUrl).header("User-Agent", USER_AGENT).build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val bytes = res.body.bytes()
                if (bytes.size > MAX_IMAGE_BYTES) return@use null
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

    companion object {
        private const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024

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

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
