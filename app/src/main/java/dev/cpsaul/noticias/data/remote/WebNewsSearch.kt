package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.ai.PlannedSearch
import dev.cpsaul.noticias.ai.SourceContrastBuilder
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ArticlePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/** Un ámbito de búsqueda: edición de Google News ([hl], [gl]) e idioma de sus artículos. */
data class Scope(val hl: String, val gl: String, val language: String, val foreign: Boolean)

/**
 * Otros medios en internet para «Contrastar» y «Contexto» (1.6.0, pedido por Saúl): busca en
 * Google News (RSS público, sin clave; Saúl lo prefirió a Bing el 8 de diciembre), saca el enlace
 * real de cada resultado, baja su página y usa su texto. Son artículos reales con su enlace; no se
 * guardan en la base de datos.
 *
 * Se envían a Google las búsquedas que propone la IA después de leer el artículo (2.10.0). Los resultados no se
 * filtran por palabras: aquí solo se quitan repetidos, y qué viene a cuento lo decide la IA. Funciona igual con
 * AiHub o con ChatGPT, y si falla se sigue con las fuentes guardadas.
 *
 * No hay alternativa europea sin clave que sirva: Qwant no tiene API pública de noticias y la de
 * Mojeek es de pago.
 */
class WebNewsSearch(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = GOOGLE_NEWS_RSS
) {
    /** Un resultado de Google News. [link] es el enlace de Google; el real se saca con [resolve]. */
    data class Hit(val title: String, val link: String, val domain: String, val publishedAt: Long, val outlet: String = domain)

    /** Sin límite de fechas (2.3.0): una pregunta puede ir de algo que pasó hace años. */
    suspend fun searchAnyDate(query: String, scope: Scope): List<Hit> = fetchHits(query, scope)

    private suspend fun fetchHits(fullQuery: String, scope: Scope): List<Hit> = withContext(Dispatchers.IO) {
        val base = endpoint.toHttpUrlOrNull() ?: return@withContext emptyList()
        val hl = scope.hl
        val gl = scope.gl
        val url = base.newBuilder()
            .addQueryParameter("q", fullQuery)
            .addQueryParameter("hl", hl)
            .addQueryParameter("gl", gl)
            .addQueryParameter("ceid", "$gl:${hl.substringBefore('-')}")
            .build()
        val body = client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Cookie", GOOGLE_CONSENT).build()).execute().use { res ->
            if (!res.isSuccessful) throw java.io.IOException("Google News HTTP ${res.code}")
            res.body.string()
        }
        parseRss(body)
    }

    /**
     * Páginas para «Contrastar»: cada búsqueda en los dos años anteriores a la noticia y también en sus fechas,
     * una por medio y alternando. Hasta la 2.10.0 solo se miraban sus fechas y salían copias de la misma nota:
     * los análisis y las posturas de cada parte suelen ser de antes. Lanza si no respondió ninguna.
     */
    suspend fun findViews(searches: List<PlannedSearch>, article: ArticleEntity, excludedDomains: Set<String>): List<ArticleEntity> =
        coroutineScope {
            val day = dayOf(article)
            fun all(filter: String) = searches.map { scopeFor(it.language, it.country) to "${it.query} $filter" }
            val hits = runAll(all("after:${day.minusYears(2)} before:$day") + all(timeFilter(article.publishedAt)))
            interleave(hits)
                .filter { (hit, _) -> SourceContrastBuilder.registrableDomain(hit.domain) !in excludedDomains }
                .let { withoutRepeats(it, article) }
                .distinctBy { (hit, _) -> SourceContrastBuilder.registrableDomain(hit.domain) }
                .take(MAX_VIEW_PAGES * 2)
                .map { (hit, scope) -> async { page(hit, scope) } }
                .awaitAll().filterNotNull()
                .take(MAX_VIEW_PAGES)
        }

    /**
     * Noticias relacionadas para «Contexto»: cada búsqueda hasta la víspera de la noticia, de hace más de un mes
     * y sin límite de fechas, para que lo de hoy no tape los antecedentes. Se bajan las primeras [pages]; de las demás queda el
     * titular, con el enlace de Google. Lanza si no respondió ninguna búsqueda.
     */
    suspend fun findRelated(searches: List<PlannedSearch>, article: ArticleEntity, pages: Int, max: Int): List<ArticleEntity> =
        coroutineScope {
            val day = dayOf(article)
            val hits = runAll(
                searches.flatMap { search ->
                    listOf("${search.query} before:$day", "${search.query} before:${day.minusDays(30)}", search.query).map { query -> scopeFor(search.language) to query }
                }
            )
            withoutRepeats(interleave(hits), article).take(max).mapIndexed { index, (hit, scope) ->
                async { (if (index < pages) page(hit, scope) else null) ?: headline(hit, scope) }
            }.awaitAll()
        }

    private fun dayOf(article: ArticleEntity): java.time.LocalDate =
        java.time.Instant.ofEpochMilli(article.publishedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
            .atZone(java.time.ZoneOffset.UTC).toLocalDate()

    /** Todas las búsquedas a la vez, cada una con sus resultados. Lanza si fallan todas. */
    private suspend fun runAll(searches: List<Pair<Scope, String>>): List<List<Pair<Hit, Scope>>> = coroutineScope {
        val results = searches.map { (scope, query) ->
            async {
                try {
                    Result.success(searchAnyDate(query, scope).take(HITS_PER_SEARCH).map { it to scope })
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }.awaitAll()
        if (results.isNotEmpty() && results.all { it.isFailure }) throw results.first().exceptionOrNull() ?: java.io.IOException("Google News")
        results.map { it.getOrDefault(emptyList()) }
    }

    /** La página de un resultado, o null si no se abre o casi no tiene texto. */
    private suspend fun page(hit: Hit, scope: Scope): ArticleEntity? = withTimeoutOrNull(PAGE_TIMEOUT_MS) {
        kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
            runCatching { resolve(hit.link)?.let { real -> downloadArticle(hit, real, scope) } }.getOrNull()
        }
    }

    /**
     * Enlace real del artículo. Los enlaces antiguos de Google News llevan la URL dentro (base64);
     * los nuevos se piden a Google como hace su web (firma y hora de la página del artículo).
     */
    internal fun resolve(link: String): String? {
        val id = articleId(link) ?: return realUrl(link)
        decodeLegacyId(id)?.let { return it }
        val page = getGoogle("https://news.google.com/rss/articles/$id") ?: return null
        val (signature, timestamp) = signatureOf(page) ?: return null
        val form = okhttp3.FormBody.Builder().add("f.req", batchRequest(id, timestamp, signature)).build()
        val response = client.newCall(
            Request.Builder().url(BATCH_ENDPOINT).header("User-Agent", USER_AGENT).header("Cookie", GOOGLE_CONSENT).post(form).build()
        ).execute().use { res -> if (res.isSuccessful) res.body.string() else null } ?: return null
        return parseBatchResponse(response)?.let { realUrl(it) }
    }

    /** En la UE Google manda a su pantalla de cookies sin esta cookie de rechazo. */
    private fun getGoogle(url: String): String? =
        client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Cookie", GOOGLE_CONSENT).build()).execute().use { res ->
            if (res.isSuccessful) res.body.string() else null
        }

    private fun downloadArticle(hit: Hit, realUrl: String, scope: Scope): ArticleEntity? {
        val html = client.newCall(Request.Builder().url(realUrl).header("User-Agent", USER_AGENT).build()).execute().use { res ->
            if (!res.isSuccessful) return null
            res.body.source().let { src ->
                src.request(MAX_PAGE_BYTES)
                src.buffer.readUtf8(minOf(src.buffer.size, MAX_PAGE_BYTES))
            }
        }
        val markdown = ArticlePage.extract(html).markdown.trim()
        if (markdown.length < MIN_TEXT_CHARS) return null
        return headline(hit, scope).copy(
            id = webId(realUrl, scope),
            contentMarkdown = markdown.take(FeedNetworkFetcher.MAX_MARKDOWN_CHARS),
            url = realUrl
        )
    }

    /** Un resultado sin su página: solo el titular, con el enlace de Google, que lleva al medio. */
    private fun headline(hit: Hit, scope: Scope) = ArticleEntity(
        id = webId(hit.link, scope),
        feedId = WEB_FEED_ID,
        title = hit.title,
        author = hit.outlet,
        contentMarkdown = "",
        url = hit.link,
        publishedAt = hit.publishedAt
    )

    /** País e idioma del ámbito en el id: «web:AT:de:…». */
    private fun webId(url: String, scope: Scope) = "$WEB_ID_PREFIX${scope.gl}:${scope.language}:" + sha(url)

    companion object {
        const val WEB_ID_PREFIX = "web:"
        const val WEB_FEED_ID = "pulse-web"
        /** Páginas de otros medios que se mandan a la IA en «Contrastar». */
        const val MAX_VIEW_PAGES = 10
        private const val GOOGLE_NEWS_RSS = "https://news.google.com/rss/search"
        private const val GOOGLE_CONSENT = "SOCS=CAESEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg; CONSENT=PENDING+987"
        private const val BATCH_ENDPOINT = "https://news.google.com/_/DotsSplashUi/data/batchexecute"
        internal const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        private const val PAGE_TIMEOUT_MS = 20_000L
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024
        private const val MIN_TEXT_CHARS = 600
        private const val HITS_PER_SEARCH = 12

        /**
         * 1.22.0 (arreglo): la búsqueda pedía siempre «when:7d», así que al contrastar una noticia guardada
         * de hace más de una semana Google solo devolvía artículos nuevos y el filtro de ±4 días los quitaba
         * todos. Para una noticia antigua se pide su ventana de fechas.
         */
        fun timeFilter(aroundMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
            if (aroundMillis <= 0L || nowMillis - aroundMillis < 5L * 24 * 60 * 60_000L) return "when:7d"
            val day = java.time.Instant.ofEpochMilli(aroundMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
            return "after:${day.minusDays(4)} before:${day.plusDays(5)}"
        }

        fun isWebArticle(article: ArticleEntity): Boolean = article.id.startsWith(WEB_ID_PREFIX)

        /** Ediciones de Google News que se pueden pedir, además de la de cada idioma. */
        private val EDITIONS = mapOf(
            "en" to setOf("US", "GB", "IN", "SG", "AU", "CA", "ZA", "IE"), "de" to setOf("DE", "AT", "CH"), "fr" to setOf("FR", "BE", "CH")
        )

        /** La edición del país si existe en ese idioma; si no, la de siempre. */
        internal fun scopeFor(language: String, country: String? = null): Scope {
            val code = language.lowercase().take(2)
            val (hl, gl) = regionFor(language)
            if (country == null || country == gl || country !in EDITIONS[code].orEmpty()) return Scope(hl, gl, code, foreign = false)
            return Scope(if (code == "en") "en-$country" else code, country, code, foreign = false)
        }

        /** El primero de cada lista, luego el segundo de cada una… */
        internal fun <T> interleave(lists: List<List<T>>): List<T> =
            (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }

        /** Quita la propia noticia, las redes sociales y los titulares repetidos (la misma nota en varios medios). */
        private fun withoutRepeats(hits: List<Pair<Hit, Scope>>, article: ArticleEntity): List<Pair<Hit, Scope>> {
            fun key(title: String) = strip(title.lowercase()).replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
            val open = key(article.title)
            return hits.distinctBy { (hit, _) -> key(hit.title) }
                .filter { (hit, _) -> key(hit.title) != open && hit.link != article.url && OutsideSearch.isUsable("https://${hit.domain}/") }
        }

        /** Nombres propios del titular (palabras en mayúscula que no abren el titular), sin tildes y en minúsculas. */
        fun names(title: String): List<String> =
            Regex("""[\p{L}][\p{L}\p{N}\-]+""").findAll(title).drop(1)
                .map { it.value }
                .filter { it.first().isUpperCase() && it.length >= 3 }
                .map { strip(it.lowercase()) }
                .filter { it !in stopWords }
                .distinct()
                .toList()

        /** Enlace http(s) que no es de Google News. */
        fun realUrl(link: String): String? {
            val url = link.trim()
            val host = url.toHttpUrlOrNull()?.host ?: return null
            return url.takeUnless { host == "news.google.com" }
        }

        fun domainOf(url: String): String? =
            url.toHttpUrlOrNull()?.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")

        /** Idioma y país de Google News según el idioma del artículo. */
        fun regionFor(language: String): Pair<String, String> = when (language.lowercase().take(2)) {
            "de" -> "de" to "AT"
            "en" -> "en-GB" to "GB"
            "fr" -> "fr" to "FR"
            else -> "es" to "ES"
        }

        /** Lee el RSS de Google News: titular sin « - Medio», dominio del medio y fecha. */
        fun parseRss(xml: String): List<Hit> {
            val doc = org.jsoup.Jsoup.parse(xml, "", org.jsoup.parser.Parser.xmlParser())
            return doc.select("item").mapNotNull { item ->
                val link = item.selectFirst("link")?.text()?.trim().orEmpty()
                val source = item.selectFirst("source")
                val domain = source?.attr("url")?.let { domainOf(it) } ?: return@mapNotNull null
                val sourceName = source.text().trim()
                val rawTitle = item.selectFirst("title")?.text()?.trim().orEmpty()
                val title = if (sourceName.isNotEmpty()) rawTitle.removeSuffix(" - $sourceName").trim() else rawTitle
                if (link.isEmpty() || title.isEmpty()) return@mapNotNull null
                val published = item.selectFirst("pubDate")?.text()?.let {
                    runCatching {
                        java.time.ZonedDateTime.parse(it.trim(), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                            .toInstant().toEpochMilli()
                    }.getOrNull()
                } ?: 0L
                Hit(title, link, domain, published, outlet = sourceName.ifEmpty { domain })
            }
        }

        /** Id del artículo en un enlace de Google News (`…/articles/<id>?oc=5`). */
        fun articleId(link: String): String? {
            val url = link.trim().toHttpUrlOrNull() ?: return null
            if (url.host != "news.google.com") return null
            val segments = url.pathSegments
            val i = segments.indexOf("articles")
            return segments.getOrNull(i + 1)?.takeIf { i >= 0 && it.isNotBlank() }
        }

        /** Formato antiguo: el id es base64 y lleva la URL dentro. Los nuevos (AU_yq…) devuelven null. */
        fun decodeLegacyId(id: String): String? {
            val bytes = runCatching { java.util.Base64.getUrlDecoder().decode(id.padEnd((id.length + 3) / 4 * 4, '=')) }
                .getOrNull() ?: return null
            val text = String(bytes, Charsets.ISO_8859_1)
            val match = Regex("""https?://[\x21-\x7E]+""").find(text) ?: return null
            return realUrl(match.value)
        }

        /** Firma y hora que la página del artículo da para pedir su enlace real. */
        fun signatureOf(html: String): Pair<String, String>? {
            val sig = Regex("""data-n-a-sg="([^"]+)"""").find(html)?.groupValues?.get(1) ?: return null
            val ts = Regex("""data-n-a-ts="([^"]+)"""").find(html)?.groupValues?.get(1) ?: return null
            return sig to ts
        }

        fun batchRequest(id: String, timestamp: String, signature: String): String {
            val inner = "[\"garturlreq\",[[\"X\",\"X\",[\"X\",\"X\"],null,null,1,1,\"US:en\",null,1,null,null,null,null,null,0,1]," +
                "\"X\",\"X\",1,[1,1,1],1,1,null,0,0,null,0],\"$id\",$timestamp,\"$signature\"]"
            return org.json.JSONArray().put(
                org.json.JSONArray().put(org.json.JSONArray().put("Fbv4je").put(inner).put(JSONObject.NULL).put("generic"))
            ).toString()
        }

        /** Saca la URL de la respuesta de Google (`)]}'` + bloques JSON). */
        fun parseBatchResponse(body: String): String? = runCatching {
            val json = body.substringAfter("\n\n").trim()
            val outer = org.json.JSONArray(json)
            for (i in 0 until outer.length()) {
                val row = outer.optJSONArray(i) ?: continue
                if (row.optString(0) != "wrb.fr" || row.optString(1) != "Fbv4je") continue
                val payload = org.json.JSONArray(row.getString(2))
                return@runCatching payload.optString(1).takeIf { it.startsWith("http") }
            }
            null
        }.getOrNull()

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

        /** Palabras de preguntar («quién», «wann», «how»…): no ayudan a encontrar páginas. */
        private val questionWords = setOf(
            "quien", "quienes", "cual", "cuales", "cuando", "donde", "cuanto", "cuanta", "cuantos", "cuantas", "porque",
            "hay", "han", "fue", "era", "esta", "este", "esto", "eso", "esa", "ese", "tiene", "hace",
            "wer", "was", "wann", "wieso", "warum", "welche", "welcher", "welches", "viel", "viele", "hat", "haben", "wurde", "war", "gibt",
            "who", "what", "when", "where", "why", "how", "which", "did", "does", "has", "have", "was", "are", "much", "many", "this", "that"
        )

        /**
         * Consulta para una pregunta del lector (2.3.0). Si la pregunta no nombra a nadie («¿y cuánto costó?»),
         * se le añaden hasta tres nombres del titular para que el buscador sepa de qué se habla.
         */
        fun questionQuery(question: String, articleTitle: String): String {
            val words = keywords(question).filter { it !in questionWords }.take(8)
            val hasNames = names(question).any { it !in questionWords }
            val context = if (hasNames) emptyList() else names(articleTitle).ifEmpty { keywords(articleTitle) }.take(3)
            return (words + context).distinct().joinToString(" ")
        }

        /** Cuántas de las palabras clave salen en el texto. */
        fun countKeywords(keywords: List<String>, text: String): Int {
            val folded = strip(text.lowercase())
            return keywords.count { Regex("""\b${Regex.escape(it)}""").containsMatchIn(folded) }
        }

        private fun strip(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")

        private fun sha(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
    }
}
