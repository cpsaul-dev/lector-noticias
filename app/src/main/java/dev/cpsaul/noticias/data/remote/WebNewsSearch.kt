package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * Otros medios en internet para el contraste (1.6.0, pedido por Saúl): busca la noticia en
 * Bing News (RSS público, sin clave), baja la página de cada resultado y saca su texto. Son
 * artículos reales con su enlace; no se guardan en la base de datos.
 *
 * Solo se envía a Bing el titular (palabras clave). No hay IA aquí: la búsqueda funciona igual con
 * AiHub o con ChatGPT, y si falla el contraste sigue con las fuentes guardadas.
 */
class WebNewsSearch(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = BING_NEWS_RSS
) {
    data class Hit(val title: String, val url: String, val domain: String, val publishedAt: Long)

    /** Resultados de la búsqueda (sin bajar las páginas). Lanza si no hay red o Bing falla. */
    suspend fun search(query: String, language: String): List<Hit> = withContext(Dispatchers.IO) {
        val base = endpoint.toHttpUrlOrNull() ?: return@withContext emptyList()
        val url = base.newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("format", "rss")
            .addQueryParameter("setlang", language)
            .addQueryParameter("mkt", marketFor(language))
            .build()
        val body = client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { res ->
            if (!res.isSuccessful) throw java.io.IOException("Bing News HTTP ${res.code}")
            res.body.string()
        }
        FeedParser.parse(body, "Bing News").items.mapNotNull { item ->
            val real = realUrl(item.url) ?: return@mapNotNull null
            val domain = domainOf(real) ?: return@mapNotNull null
            Hit(item.title.trim(), real, domain, item.publishedAt)
        }
    }

    /**
     * Artículos de otros medios sobre la misma noticia: como mucho [max], uno por dominio, que no
     * estén en [excludedDomains], publicados cerca de [aroundMillis] y que de verdad hablen de lo
     * mismo (comparten palabras clave del titular). El texto se baja de su página.
     */
    suspend fun findOtherOutlets(
        title: String,
        language: String,
        excludedDomains: Set<String>,
        aroundMillis: Long,
        max: Int = MAX_RESULTS
    ): List<ArticleEntity> = coroutineScope {
        val query = keywordQuery(title)
        if (query.isBlank()) return@coroutineScope emptyList()
        val hits = search(query, language)
            .filter { it.domain !in excludedDomains }
            .filter { aroundMillis <= 0L || it.publishedAt <= 0L || kotlin.math.abs(it.publishedAt - aroundMillis) <= MAX_DISTANCE_MS }
            .distinctBy { it.domain }
            .take(max * 2)
        val pages = hits.map { hit ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(PAGE_TIMEOUT_MS) { runCatching { downloadArticle(hit) }.getOrNull() }
            }
        }.awaitAll().filterNotNull()
        val keywords = keywords(title)
        pages.filter { sharesTopic(keywords, it) }.take(max)
    }

    private fun downloadArticle(hit: Hit): ArticleEntity? {
        val html = client.newCall(Request.Builder().url(hit.url).header("User-Agent", USER_AGENT).build()).execute().use { res ->
            if (!res.isSuccessful) return null
            res.body.source().let { src ->
                src.request(MAX_PAGE_BYTES)
                src.buffer.readUtf8(minOf(src.buffer.size, MAX_PAGE_BYTES))
            }
        }
        val markdown = ReadabilityMarkdownExtractor.htmlToMarkdown(html).trim()
        if (markdown.length < MIN_TEXT_CHARS) return null
        return ArticleEntity(
            id = WEB_ID_PREFIX + sha(hit.url),
            feedId = WEB_FEED_ID,
            title = hit.title,
            author = hit.domain,
            contentMarkdown = markdown.take(FeedNetworkFetcher.MAX_MARKDOWN_CHARS),
            url = hit.url,
            publishedAt = hit.publishedAt
        )
    }

    companion object {
        const val WEB_ID_PREFIX = "web:"
        const val WEB_FEED_ID = "pulse-web"
        const val MAX_RESULTS = 3
        private const val BING_NEWS_RSS = "https://www.bing.com/news/search"
        private const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        private const val PAGE_TIMEOUT_MS = 12_000L
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024
        private const val MIN_TEXT_CHARS = 600
        private const val MAX_DISTANCE_MS = 4L * 24 * 60 * 60_000L

        fun isWebArticle(article: ArticleEntity): Boolean = article.id.startsWith(WEB_ID_PREFIX)

        /** Los enlaces de Bing pasan por «apiclick.aspx?…&url=<real>»: se usa el real. */
        fun realUrl(link: String): String? {
            val parsed = link.trim().toHttpUrlOrNull() ?: return null
            val inner = parsed.queryParameter("url")
            val target = if (parsed.host.endsWith("bing.com") && inner != null) inner else link.trim()
            return target.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?.takeUnless { it.toHttpUrlOrNull()?.host?.endsWith("bing.com") == true }
        }

        fun domainOf(url: String): String? =
            url.toHttpUrlOrNull()?.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")

        private fun marketFor(language: String): String = when (language.lowercase().take(2)) {
            "de" -> "de-AT"
            "en" -> "en-GB"
            else -> "es-ES"
        }

        private val stopWords = setOf(
            "el", "la", "los", "las", "un", "una", "de", "del", "en", "y", "o", "a", "por", "para", "con", "sin",
            "sobre", "que", "se", "su", "sus", "al", "es", "son", "tras", "ante", "como", "mas", "pero",
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "und", "oder", "mit", "von", "zu", "im",
            "in", "auf", "fur", "ist", "sind", "nach", "bei", "aus", "wie", "the", "of", "and", "to", "for", "on", "with"
        )

        /** Palabras con significado del titular (sin tildes ni palabras vacías). */
        fun keywords(title: String): List<String> =
            Regex("""[\p{L}\p{N}]{3,}""").findAll(strip(title.lowercase())).map { it.value }
                .filter { it !in stopWords }
                .distinct()
                .toList()

        /** Consulta para el buscador: las 8 primeras palabras clave del titular. */
        fun keywordQuery(title: String): String = keywords(title).take(8).joinToString(" ")

        /** El artículo habla de lo mismo si contiene al menos la mitad de las palabras clave (y mínimo 2). */
        fun sharesTopic(keywords: List<String>, article: ArticleEntity): Boolean {
            if (keywords.isEmpty()) return false
            val text = strip("${article.title}\n${article.contentMarkdown}".lowercase())
            val found = keywords.count { Regex("""\b${Regex.escape(it)}""").containsMatchIn(text) }
            return found >= maxOf(2, (keywords.size + 1) / 2)
        }

        private fun strip(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")

        private fun sha(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
    }
}
