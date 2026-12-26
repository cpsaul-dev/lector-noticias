package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.ai.WebLink
import dev.cpsaul.noticias.ai.WebPage
import dev.cpsaul.noticias.ai.WebQuestions
import dev.cpsaul.noticias.domain.engine.ArticlePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/**
 * Páginas de fuera del artículo para «Preguntar» (2.3.0). Dos trabajos, los dos sin IA:
 * - [find]: con AiHub, que no puede buscar, encuentra páginas en Google News y Wikipedia (sin clave).
 * - [download]: baja las páginas que dio el buscador, sea este o ChatGPT, y saca su texto. Las de pago,
 *   las que no se abren y las que casi no tienen texto se descartan.
 */
class OutsideSearch(
    private val client: OkHttpClient = defaultClient(),
    private val news: WebNewsSearch = WebNewsSearch(client)
) {
    /** Enlaces para la pregunta. Lanza [IOException] solo si no respondió ningún buscador. */
    suspend fun find(
        question: String,
        articleTitle: String,
        outputLanguage: String,
        articleLanguage: String
    ): List<WebLink> = coroutineScope {
        val query = WebNewsSearch.questionQuery(question, articleTitle)
        if (query.isBlank()) return@coroutineScope emptyList()
        val languages = listOf(outputLanguage, articleLanguage).filter { it in SUPPORTED }.distinct().ifEmpty { listOf("es") }
        val newsSearches = languages.map { lang -> async { attempt { newsLinks(query, lang) } } }
        val wikiSearches = languages.map { lang -> async { attempt { wikipediaLinks(query, lang) } } }
        val fromNews = newsSearches.awaitAll()
        val fromWiki = wikiSearches.awaitAll()
        val all = fromNews + fromWiki
        if (all.all { it.isFailure }) throw all.first().exceptionOrNull() ?: IOException("Sin respuesta")
        // Se alternan noticias y Wikipedia para que ninguna llene los huecos.
        interleave(fromNews.flatMap { it.getOrDefault(emptyList()) }, fromWiki.flatMap { it.getOrDefault(emptyList()) })
    }

    /** Baja hasta [max] páginas, en el orden del buscador, una por medio. */
    suspend fun download(links: List<WebLink>, excludedUrl: String, max: Int = WebQuestions.MAX_PAGES): List<WebPage> =
        coroutineScope {
            links.filter { isUsable(it.url) && !sameUrl(it.url, excludedUrl) }
                .distinctBy { comparable(it.url) }
                .take(max * 2)
                .map { link -> async { withTimeoutOrNull(PAGE_TIMEOUT_MS) { attempt { page(link) }.getOrNull() } } }
                .awaitAll()
                .filterNotNull()
                .filterNot { sameUrl(it.url, excludedUrl) }
                .distinctBy { WebNewsSearch.domainOf(it.url) }
                .take(max)
        }

    private suspend fun newsLinks(query: String, language: String): List<WebLink> {
        val (hl, gl) = WebNewsSearch.regionFor(language)
        return news.searchAnyDate(query, Scope(hl, gl, language, foreign = false))
            .distinctBy { it.domain }
            .take(NEWS_PER_LANGUAGE)
            .map { WebLink(it.link, it.title) }
    }

    private suspend fun wikipediaLinks(query: String, language: String): List<WebLink> {
        val url = wikipediaApi("$language.wikipedia.org")
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", query)
            .addQueryParameter("srlimit", WIKI_PER_LANGUAGE.toString())
            .build()
        val hits = JSONObject(get(url)).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        return (0 until hits.length()).mapNotNull { hits.optJSONObject(it)?.optString("title")?.takeIf(String::isNotBlank) }
            .map { title ->
                val page = HttpUrl.Builder().scheme("https").host("$language.wikipedia.org")
                    .addPathSegment("wiki").addPathSegment(title.replace(' ', '_')).build()
                WebLink(page.toString(), title)
            }
    }

    private suspend fun page(link: WebLink): WebPage? {
        val real = if (WebNewsSearch.articleId(link.url) != null) {
            runInterruptible(Dispatchers.IO) { news.resolve(link.url) } ?: return null
        } else {
            link.url
        }
        val url = real.toHttpUrlOrNull()?.takeIf { isUsable(real) } ?: return null
        if (url.host.endsWith(".wikipedia.org") && url.pathSegments.firstOrNull() == "wiki") return wikipediaPage(url)
        return parsePage(get(url), url.toString(), link.title)
    }

    /** El texto limpio que da la propia Wikipedia, sin llamadas a notas ni tablas dentro de las frases. */
    private suspend fun wikipediaPage(url: HttpUrl): WebPage? {
        val title = url.pathSegments.drop(1).joinToString("/").replace('_', ' ')
        val api = wikipediaApi(url.host.replace(".m.wikipedia.org", ".wikipedia.org"))
            .addQueryParameter("prop", "extracts")
            .addQueryParameter("explaintext", "1")
            .addQueryParameter("redirects", "1")
            .addQueryParameter("titles", title)
            .build()
        val pages = JSONObject(get(api)).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val page = pages.keys().asSequence().mapNotNull { pages.optJSONObject(it) }.firstOrNull() ?: return null
        val text = page.optString("extract").lines().filterNot { it.trim().startsWith("==") }
            .map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")
        if (text.length < MIN_WIKI_CHARS) return null
        return WebPage(url.toString(), "Wikipedia", page.optString("title").ifBlank { title }, text.take(MAX_TEXT_CHARS))
    }

    private suspend fun get(url: HttpUrl): String = runInterruptible(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).header("User-Agent", WebNewsSearch.USER_AGENT).build()).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            // El buscador puede haberse equivocado y la página redirigir a la red de casa.
            if (!isUsable(res.request.url.toString())) throw IOException("Dirección no permitida")
            val source = res.body.source()
            source.request(MAX_PAGE_BYTES)
            val charset = res.body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            source.buffer.readString(minOf(source.buffer.size, MAX_PAGE_BYTES), charset)
        }
    }

    private fun wikipediaApi(host: String) = HttpUrl.Builder().scheme("https").host(host)
        .addPathSegments("w/api.php").addQueryParameter("action", "query").addQueryParameter("format", "json")

    companion object {
        private val SUPPORTED = setOf("es", "en", "de")
        private const val NEWS_PER_LANGUAGE = 4
        private const val WIKI_PER_LANGUAGE = 2
        private const val PAGE_TIMEOUT_MS = 20_000L
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024
        private const val MIN_TEXT_CHARS = 400
        private const val MIN_WIKI_CHARS = 100
        private const val MAX_TEXT_CHARS = 60_000

        /** Redes sociales y foros: cualquiera escribe en ellos, no sirven para respaldar una respuesta. */
        private val notSources = setOf(
            "facebook.com", "instagram.com", "x.com", "twitter.com", "tiktok.com", "reddit.com", "quora.com",
            "pinterest.com", "youtube.com", "youtu.be", "threads.net", "t.me", "linkedin.com"
        )

        internal fun parsePage(html: String, url: String, fallbackTitle: String): WebPage? {
            val content = ArticlePage.extract(html)
            // Solo para suscriptores: lo que se ve es la entradilla, y no basta para comprobar una respuesta.
            if (content.subscribersOnly) return null
            val text = content.markdown.trim()
            if (text.length < MIN_TEXT_CHARS) return null
            val doc = Jsoup.parse(html)
            fun meta(vararg names: String) = names.firstNotNullOfOrNull { name ->
                doc.selectFirst("meta[property=$name], meta[name=$name]")?.attr("content")?.trim()?.takeIf(String::isNotBlank)
            }
            val domain = WebNewsSearch.domainOf(url) ?: return null
            return WebPage(
                url = url,
                outlet = domain,
                title = meta("og:title") ?: fallbackTitle.ifBlank { doc.title() },
                text = text.take(MAX_TEXT_CHARS),
                publishedAt = meta("article:published_time")?.let { raw ->
                    runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
                } ?: 0L
            )
        }

        /** http(s) en internet: ni redes sociales ni direcciones de la red de casa. */
        internal fun isUsable(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            val host = parsed.host
            if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") || host.contains(':')) return false
            if (Regex("""[\d.]+""").matches(host)) return false
            return notSources.none { host == it || host.endsWith(".$it") }
        }

        private fun comparable(url: String): String {
            val parsed = url.toHttpUrlOrNull() ?: return url
            val query = parsed.queryParameterNames.filterNot { it.startsWith("utm_") }.sorted()
                .joinToString("&") { "$it=${parsed.queryParameter(it)}" }
            return "${WebNewsSearch.domainOf(url)}${parsed.encodedPath.trimEnd('/')}?$query"
        }

        internal fun sameUrl(a: String, b: String): Boolean = comparable(a) == comparable(b)

        private fun <T> interleave(a: List<T>, b: List<T>): List<T> =
            (0 until maxOf(a.size, b.size)).flatMap { listOfNotNull(a.getOrNull(it), b.getOrNull(it)) }

        private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

        /** Un nombre público no puede llevar a un aparato de la red de casa. */
        private val publicDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname)
                    .filterNot { it.isSiteLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress || it.isAnyLocalAddress }
                    .ifEmpty { throw UnknownHostException(hostname) }
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .dns(publicDns)
            .build()
    }
}
