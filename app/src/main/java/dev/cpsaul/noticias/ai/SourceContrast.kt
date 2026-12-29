package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** Un medio que entra en el contraste: el artículo suyo que se manda a la IA. */
data class ContrastCandidate(
    val number: Int,
    val sourceName: String,
    val article: ArticleEntity
)

/** Hecho que cuentan al menos dos medios, con los nombres de esos medios. */
data class ContrastPoint(
    val text: String,
    val sources: List<String>
)

/**
 * Lo que la IA dice de un medio. [quote] solo llega si aparece literalmente en el texto del
 * artículo; si no aparece, [focus] también se descarta y [quoteRejected] queda en true.
 */
data class ContrastEntry(
    val sourceName: String,
    val article: ArticleEntity,
    val focus: String?,
    val quote: String?,
    val quoteRejected: Boolean
)

data class SourceContrast(
    val points: List<ContrastPoint>,
    val entries: List<ContrastEntry>,
    val missing: String?,
    /** Medios que se encontraron en internet y entraron en el contraste. */
    val webCount: Int = 0,
    /** La búsqueda en internet falló (sin red o el buscador no respondió): solo tus fuentes. */
    val webFailed: Boolean = false,
    /** Países (ISO) de los medios encontrados en internet, en orden de aparición. */
    val webCountries: List<String> = emptyList(),
    /** País del artículo abierto según su idioma (el primer ámbito de búsqueda). */
    val homeCountry: String? = null
) {
    /** true si se buscó en internet y no apareció ningún medio de otro país (P4: se dice). */
    val noForeignOutlets: Boolean
        get() = homeCountry != null && !webFailed && webCountries.none { it != homeCountry }
}

/**
 * Contraste de puntos de vista con artículos reales del mismo suceso.
 *
 * - Solo hay contraste con al menos [MIN_SOURCES] medios distintos: si no, no se llama a la IA.
 * - A la IA se le manda un extracto de cada artículo (titular, entradilla y primeros párrafos).
 * - Cada cita que devuelve la IA se busca en el texto del artículo; si no está, se descarta.
 */
object SourceContrastBuilder {

    const val MIN_SOURCES = 2
    const val MAX_SOURCES = 6
    const val MIN_QUOTE_WORDS = 5
    private const val TOTAL_EXCERPT_BUDGET = 7_000

    /** Un artículo por medio (el más largo), con el medio del artículo abierto primero. */
    fun selectSources(
        current: ArticleEntity,
        group: List<ArticleEntity>,
        sourceNameOf: (ArticleEntity) -> String
    ): List<ContrastCandidate> {
        val all = (listOf(current) + group).distinctBy { it.id }
        // Un medio es un dominio, no un feed: dos secciones del mismo periódico son un solo medio.
        val keyOf: (ArticleEntity) -> String = { outletKey(it, sourceNameOf(it)) }
        val currentKey = keyOf(current)
        val byOutlet = all.groupBy(keyOf).filterKeys { it.isNotBlank() }
        val ordered = byOutlet.entries.sortedWith(
            compareByDescending<Map.Entry<String, List<ArticleEntity>>> { it.key == currentKey }
                .thenByDescending { entry -> entry.value.maxOf { it.publishedAt } }
        )
        // P4 (1.8.0): tras el medio abierto, se alternan tus fuentes y cada país de internet,
        // para que ningún grupo llene el contraste.
        val first = ordered.filter { it.key == currentKey }
        val buckets = ordered.filter { it.key != currentKey }
            .groupBy { entry -> entry.value.firstNotNullOfOrNull { dev.cpsaul.noticias.data.remote.WebNewsSearch.scopeOf(it)?.first } ?: "" }
            .values.map { it.toMutableList() }
        val interleaved = mutableListOf<Map.Entry<String, List<ArticleEntity>>>()
        while (buckets.any { it.isNotEmpty() }) {
            buckets.forEach { bucket -> if (bucket.isNotEmpty()) interleaved += bucket.removeAt(0) }
        }
        return (first + interleaved).take(MAX_SOURCES).mapIndexed { index, (key, articles) ->
            val chosen = if (key == currentKey) current
            else articles.maxBy { it.contentMarkdown.length }
            ContrastCandidate(number = index + 1, sourceName = sourceNameOf(chosen).trim(), article = chosen)
        }
    }

    /** Dominio del artículo sin «www.» (o el nombre del medio si no hay URL). */
    fun outletKey(article: ArticleEntity, sourceName: String): String {
        val host = runCatching { java.net.URI(article.url.trim()).host }.getOrNull()
            ?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
        if (!host.isNullOrBlank()) return registrableDomain(host)
        return sourceName.trim().lowercase()
    }

    /** «feeds.elpais.com» y «elpais.com» son el mismo medio; «bbc.co.uk» guarda sus dos últimas partes. */
    internal fun registrableDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return parts.joinToString(".")
        val secondLevel = parts[parts.size - 2]
        val keep = if (secondLevel in setOf("co", "com", "org", "gv", "or", "ac", "gob", "net") && secondLevel.length <= 3) 3 else 2
        return parts.takeLast(keep).joinToString(".")
    }

    fun hasEnoughSources(candidates: List<ContrastCandidate>): Boolean = candidates.size >= MIN_SOURCES

    /** Extracto que se manda a la IA: titular, entradilla y los primeros párrafos hasta [maxChars]. */
    fun excerpt(article: ArticleEntity, maxChars: Int): String {
        val body = plainText(article.contentMarkdown)
        val lead = ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown.take(2_000))
        val text = if (lead.isNotBlank() && !body.startsWith(plainText(lead).take(40))) "${plainText(lead)}\n$body" else body
        return PromptData.smartTruncate(text, maxChars)
    }

    fun perSourceBudget(count: Int): Int = (TOTAL_EXCERPT_BUDGET / count.coerceAtLeast(1)).coerceIn(600, 1_800)

    fun toPromptItems(candidates: List<ContrastCandidate>): List<StorySourceItem> {
        val budget = perSourceBudget(candidates.size)
        return candidates.map { StorySourceItem(it.sourceName, it.article.title, excerpt(it.article, budget)) }
    }

    /**
     * Lee el JSON de la IA y comprueba cada cita en el artículo de su medio. Devuelve null si
     * la respuesta no se puede leer o no queda nada útil.
     */
    /**
     * Lee la respuesta de la IA. 1.8.0 (P0): además de las citas, cada hecho, enfoque y «falta» se
     * comprueba con [GroundingChecker] contra el texto de los medios a los que se atribuye: si trae
     * cifras, nombres o etiquetas políticas que no están, se quita. [outputLanguage] null = no se
     * comparan nombres (solo cifras y etiquetas).
     */
    fun parse(rawResponse: String, candidates: List<ContrastCandidate>, outputLanguage: String? = null): SourceContrast? {
        val cleaned = stripCodeFences(rawResponse).trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        val byNumber = candidates.associateBy { it.number }
        val textOf: (ContrastCandidate) -> String = { "${it.sourceName}\n${it.article.title}\n${it.article.contentMarkdown}" }
        val checkNames = outputLanguage != null && candidates.all {
            GroundingChecker.namesComparable(outputLanguage, dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(it.article.contentMarkdown))
        }
        fun grounded(text: String, among: List<ContrastCandidate>): Boolean =
            GroundingChecker.check(text, among.map(textOf), checkNames, outputLanguage).isGrounded
        // 1.8.1: un hecho «compartido» tiene que estar en cada medio que se cita, no en la suma de todos.
        fun groundedInEach(text: String, among: List<ContrastCandidate>): Boolean = among.all { grounded(text, listOf(it)) }

        val points = obj.optJSONArray("coincidencias").objects().mapNotNull { item ->
            val text = item.optString("hecho").trim()
            val cited = item.optJSONArray("fuentes").ints().mapNotNull { byNumber[it] }.distinctBy { it.sourceName }
            val sources = cited.map { it.sourceName }
            if (text.isBlank() || sources.size < MIN_SOURCES || !groundedInEach(text, cited)) null else ContrastPoint(text, sources)
        }

        val answered = obj.optJSONArray("medios").objects().mapNotNull { item ->
            val candidate = byNumber[item.optInt("fuente", -1)] ?: return@mapNotNull null
            candidate.number to item
        }.toMap()

        val entries = candidates.map { candidate ->
            val item = answered[candidate.number]
            val focus = item?.optString("enfoque")?.trim().orEmpty()
            val quote = item?.optString("cita")?.trim()?.trim('"', '«', '»', '“', '”')?.trim().orEmpty()
            val verified = quote.isNotBlank() && QuoteMatcher.appearsIn(quote, candidate.article)
            ContrastEntry(
                sourceName = candidate.sourceName,
                article = candidate.article,
                focus = focus.takeIf { verified && it.isNotBlank() && grounded(it, listOf(candidate)) },
                quote = quote.takeIf { verified },
                quoteRejected = item != null && !verified
            )
        }

        val missing = obj.optString("falta").trim().takeIf { it.isNotBlank() && grounded(it, candidates) }
        if (points.isEmpty() && entries.none { it.quote != null }) return null
        return SourceContrast(points = points, entries = entries, missing = missing)
    }

    fun unavailableMessage(exception: AIException): String = when (exception) {
        is AIException.CloudPolicyBlocked ->
            "AiHub no tiene permitida la nube para el contraste. Permítela en AiHub o conecta ChatGPT en Ajustes › IA."
        is AIException.OfflineAndCloudRequired ->
            "No hay conexión para pedir el contraste a la IA."
        is AIException.LocalModelOutOfMemory ->
            "El modelo local de AiHub no tiene memoria suficiente en este momento."
        is AIException.ExecutionTimeout ->
            "${exception.sourceName ?: "La IA"} tardó demasiado en responder. Inténtalo de nuevo en unos segundos."
        is AIException.RemoteError -> AiOpinionLabeler.friendlyRemoteErrorMessage(exception.detail)
    }

    private fun plainText(markdown: String): String =
        markdown
            .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), " ")
            .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            .replace(Regex("""(?m)^\s{0,3}(#{1,6}|>|[-*+])\s+"""), "")
            .replace(Regex("""[*_`]+"""), "")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{2,}"""), "\n")
            .trim()

    private fun stripCodeFences(text: String): String =
        text.replace(Regex("""^\s*```[a-zA-Z]*\s*"""), "").replace(Regex("""\s*```\s*$"""), "")

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.ints(): List<Int> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { i ->
            when (val v = opt(i)) {
                is Number -> v.toInt()
                is String -> v.trim().removePrefix("[").removeSuffix("]").toIntOrNull()
                else -> null
            }
        }
}

/** Comprueba que una cita está, palabra por palabra, en el titular o el texto de un artículo. */
object QuoteMatcher {

    fun appearsIn(quote: String, article: ArticleEntity): Boolean =
        appearsIn(quote, "${article.title}\n${article.contentMarkdown}")

    fun appearsIn(quote: String, text: String): Boolean {
        val q = normalize(quote)
        if (q.split(' ').count { it.isNotBlank() } < SourceContrastBuilder.MIN_QUOTE_WORDS) return false
        return normalize(InjectionFilter.clean(text)).contains(q)
    }

    /**
     * El párrafo del texto donde está [quote] (párrafos separados por una línea en blanco), o null.
     * Sirve para comprobar algo contra la parte exacta del artículo y no contra todo (1.8.1).
     */
    fun paragraphOf(quote: String, text: String): String? {
        val q = normalize(quote)
        if (q.isBlank()) return null
        return InjectionFilter.clean(text).split(Regex("""\n\s*\n""")).firstOrNull { normalize(it).contains(q) }
    }

    /** Minúsculas, sin marcas de Markdown, comillas ni guiones distintos, y espacios simples. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .replace("­", "")
            .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            .lowercase()
            .replace(Regex("""[«»“”„‟"'‘’‚‛*_`#>]"""), "")
            .replace(Regex("""[‐‑‒–—―]"""), "-")
            .replace("…", "...")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', ',', ';', ':')
}
