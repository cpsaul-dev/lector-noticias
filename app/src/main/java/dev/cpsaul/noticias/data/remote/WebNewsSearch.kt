package dev.cpsaul.noticias.data.remote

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

/**
 * Otros medios en internet para el contraste (1.6.0, pedido por Saúl): busca la noticia en
 * Google News (RSS público, sin clave; Saúl lo prefirió a Bing el 8 de diciembre), saca el enlace
 * real de cada resultado, baja su página y usa su texto. Son artículos reales con su enlace; no se
 * guardan en la base de datos.
 *
 * Solo se envía a Google el titular (palabras clave). No hay IA aquí: la búsqueda funciona igual
 * con AiHub o con ChatGPT, y si falla el contraste sigue con las fuentes guardadas.
 *
 * No hay alternativa europea sin clave que sirva: Qwant no tiene API pública de noticias y la de
 * Mojeek es de pago.
 */
/** Un ámbito de búsqueda: edición de Google News ([hl], [gl]) e idioma de sus artículos. */
data class Scope(val hl: String, val gl: String, val language: String, val foreign: Boolean)

class WebNewsSearch(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = GOOGLE_NEWS_RSS
) {
    /** Un resultado de Google News. [link] es el enlace de Google; el real se saca con [resolve]. */
    data class Hit(val title: String, val link: String, val domain: String, val publishedAt: Long)

    /** Resultados de la búsqueda (sin bajar las páginas). Lanza si no hay red o Google falla. */
    suspend fun search(query: String, language: String): List<Hit> {
        val (hl, gl) = regionFor(language)
        return search(query, Scope(hl, gl, language.lowercase().take(2), foreign = false))
    }

    /** Búsqueda en la edición de Google News de un ámbito (país e idioma). */
    suspend fun search(query: String, scope: Scope, aroundMillis: Long = 0L): List<Hit> =
        fetchHits("$query ${timeFilter(aroundMillis)}", scope)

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
     * Artículos de otros medios sobre la misma noticia: como mucho [max], uno por dominio, que no
     * estén en [excludedDomains], publicados cerca de [aroundMillis] y que de verdad hablen de lo
     * mismo (comparten palabras clave del titular). El texto se baja de su página.
     */
    suspend fun findOtherOutlets(
        title: String,
        language: String,
        excludedDomains: Set<String>,
        aroundMillis: Long,
        perScope: Int = PER_SCOPE
    ): List<ArticleEntity> = coroutineScope {
        val keywords = keywords(title)
        val names = names(title)
        // P4 (1.8.0): tres ámbitos, el del artículo, otro país del mismo idioma y uno internacional.
        val scopes = scopesFor(language)
        val results = scopes.map { scope ->
            async {
                val query = if (scope.foreign) names.takeIf { it.size >= 2 }?.take(5)?.joinToString(" ").orEmpty() else keywordQuery(title)
                if (query.isBlank()) return@async null
                runCatching {
                    val hits = search(query, scope, aroundMillis)
                        .filter { it.domain !in excludedDomains }
                        .filter { aroundMillis <= 0L || it.publishedAt <= 0L || kotlin.math.abs(it.publishedAt - aroundMillis) <= MAX_DISTANCE_MS }
                        .distinctBy { it.domain }
                        .take(perScope * 2)
                    hits.map { hit ->
                        async(Dispatchers.IO) {
                            withTimeoutOrNull(PAGE_TIMEOUT_MS) {
                                runCatching { resolve(hit.link)?.let { real -> downloadArticle(hit, real, scope) } }.getOrNull()
                            }
                        }
                    }.awaitAll().filterNotNull()
                        .filter { if (scope.foreign) sharesNames(names, it) else sharesTopic(keywords, it) }
                        .take(perScope)
                }
            }
        }.awaitAll().filterNotNull()
        if (results.isEmpty()) return@coroutineScope emptyList()
        // Sin red no responde ningún ámbito: se avisa como antes.
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull() ?: java.io.IOException("Google News")
        results.flatMap { it.getOrDefault(emptyList()) }.distinctBy { domainOf(it.url) }
    }

    /**
     * Noticias del mismo tema en otras fechas (2.9.0, «Contexto»): se buscan [terms] (salen del artículo) sin
     * límite de fechas y otra vez de hace más de un mes, para que las recientes no tapen los antecedentes. Se
     * baja la página de cada una y solo queda la que de verdad habla del tema. Las del mismo día no entran:
     * eso es «Contrastar».
     */
    suspend fun findTopicHistory(
        terms: List<String>,
        language: String,
        aroundMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ArticleEntity> = coroutineScope {
        if (terms.size < MIN_TOPIC_TERMS || aroundMillis <= 0L) return@coroutineScope emptyList()
        val query = terms.joinToString(" ")
        val (home, sameLanguage) = scopesFor(language)
        val day = java.time.Instant.ofEpochMilli(aroundMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        val searches = buildList {
            add("$query before:$day" to home)
            add("$query before:${day.minusDays(30)}" to home)
            add("$query before:$day" to sameLanguage)
            // Una noticia guardada de hace días también tiene continuación.
            if (nowMillis - aroundMillis > 2 * DAY_MS) add("$query after:$day" to home)
        }
        val results = searches.map { (q, scope) ->
            async {
                try {
                    Result.success(searchAnyDate(q, scope).take(HITS_PER_SEARCH).map { it to scope })
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }.awaitAll()
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull() ?: java.io.IOException("Google News")
        val hits = results.flatMap { it.getOrDefault(emptyList()) }
            .filter { (hit, _) -> hit.publishedAt in 1..nowMillis && kotlin.math.abs(hit.publishedAt - aroundMillis) >= DAY_MS }
            .filter { (hit, _) -> countKeywords(terms, hit.title) >= MIN_TOPIC_TERMS }
            .distinctBy { (hit, _) -> strip(hit.title.lowercase()) }
            .distinctBy { (hit, _) -> hit.publishedAt / DAY_MS }
            .sortedBy { (hit, _) -> hit.publishedAt }
        dev.cpsaul.noticias.ai.TopicTimelineBuilder.spread(hits, MAX_HISTORY_PAGES).map { (hit, scope) ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(PAGE_TIMEOUT_MS) {
                    kotlinx.coroutines.runInterruptible {
                        runCatching { resolve(hit.link)?.let { real -> downloadArticle(hit, real, scope) } }.getOrNull()
                    }
                }
            }
        }.awaitAll().filterNotNull()
            .filter { countKeywords(terms, "${it.title}\n${it.contentMarkdown}") >= MIN_TOPIC_TERMS }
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
        return ArticleEntity(
            // País e idioma del ámbito en el id, para enseñarlos en el contraste: «web:AT:de:…».
            id = "$WEB_ID_PREFIX${scope.gl}:${scope.language}:" + sha(realUrl),
            feedId = WEB_FEED_ID,
            title = hit.title,
            author = hit.domain,
            contentMarkdown = markdown.take(FeedNetworkFetcher.MAX_MARKDOWN_CHARS),
            url = realUrl,
            publishedAt = hit.publishedAt
        )
    }

    companion object {
        const val WEB_ID_PREFIX = "web:"
        const val WEB_FEED_ID = "pulse-web"
        /** Medios como mucho por ámbito (país e idioma), para que ninguno llene el contraste. */
        const val PER_SCOPE = 2
        private const val GOOGLE_NEWS_RSS = "https://news.google.com/rss/search"
        private const val GOOGLE_CONSENT = "SOCS=CAESEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg; CONSENT=PENDING+987"
        private const val BATCH_ENDPOINT = "https://news.google.com/_/DotsSplashUi/data/batchexecute"
        internal const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        private const val PAGE_TIMEOUT_MS = 20_000L
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024
        private const val MIN_TEXT_CHARS = 600
        private const val DAY_MS = 24L * 60 * 60_000L

        /** Con menos de dos palabras del tema no se sabe si dos noticias hablan de lo mismo. */
        private const val MIN_TOPIC_TERMS = 2
        private const val HITS_PER_SEARCH = 40
        private const val MAX_HISTORY_PAGES = 12
        private const val MAX_DISTANCE_MS = 4L * 24 * 60 * 60_000L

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

        /** País (código ISO, «AT») e idioma («de») de un artículo encontrado en internet, o null. */
        fun scopeOf(article: ArticleEntity): Pair<String, String>? {
            if (!isWebArticle(article)) return null
            val parts = article.id.removePrefix(WEB_ID_PREFIX).split(':')
            return if (parts.size >= 3) parts[0] to parts[1] else null
        }

        /**
         * Ámbitos de búsqueda para un artículo en [language]: su país, otro país con el mismo idioma
         * y uno internacional en otro idioma. En el internacional se busca por nombres propios.
         */
        fun scopesFor(language: String): List<Scope> = when (language.lowercase().take(2)) {
            "de" -> listOf(Scope("de", "AT", "de", false), Scope("de", "DE", "de", false), Scope("en-GB", "GB", "en", true))
            "en" -> listOf(Scope("en-GB", "GB", "en", false), Scope("en-US", "US", "en", false), Scope("es", "ES", "es", true))
            else -> listOf(Scope("es", "ES", "es", false), Scope("es-419", "MX", "es", false), Scope("en-GB", "GB", "en", true))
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

        /**
         * En otro idioma, el artículo habla de lo mismo si nombra al menos dos de los nombres del
         * titular. Con menos de dos nombres no se puede saber y no se busca fuera.
         */
        fun sharesNames(names: List<String>, article: ArticleEntity): Boolean {
            if (names.size < 2) return false
            val text = strip("${article.title}\n${article.contentMarkdown}".lowercase())
            val found = names.count { Regex("""\b${Regex.escape(it)}""").containsMatchIn(text) }
            return found >= 2
        }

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
                Hit(title, link, domain, published)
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
