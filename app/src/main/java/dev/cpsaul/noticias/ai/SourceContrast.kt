package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.factcheck.FactCheckRecheck
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.CoverageSignalsEngine
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** Un medio que entra en el contraste: el artículo suyo que se manda a la IA. */
data class ContrastCandidate(
    val number: Int,
    val sourceName: String,
    val article: ArticleEntity
)

/** Qué aporta un punto del contraste. */
enum class ClaimKind(val jsonKey: String) {
    /** Lo cuentan al menos dos medios. */
    SHARED("coincide"),

    /** Los medios dan versiones distintas: se enseñan las citas, sin decir quién acierta. */
    DIFFERENT("difiere"),

    /** Un dato de otro medio que no está en lo que estás leyendo. */
    ADDED("anade");

    companion object {
        fun fromJson(key: String): ClaimKind? {
            val clean = key.trim().lowercase().replace('ñ', 'n')
            return entries.firstOrNull { it.jsonKey == clean }
        }
    }
}

/** Una cita numerada: el texto literal, comprobado en la página de su medio, y el artículo que se abre. */
data class ContrastCitation(
    val number: Int,
    val sourceName: String,
    val quote: String,
    val article: ArticleEntity
)

/** Una frase de la IA con los números de las citas que la respaldan. */
data class ContrastClaim(
    val kind: ClaimKind,
    val text: String,
    val citations: List<Int>
)

/** Lo que queda de la respuesta de la IA después de comprobarla. */
data class CheckedClaims(
    val claims: List<ContrastClaim>,
    val citations: List<ContrastCitation>,
    /** Frases que se quitaron porque no se pudieron comprobar. */
    val dropped: Int
)

/**
 * «Contrastar» (2.9.0, Saúl): primero los verificadores ([verifiers], sin IA) y después lo que cuentan otros
 * medios, cada frase con sus citas [1] [2] [3].
 */
data class SourceContrast(
    /** null mientras se consulta a los verificadores o si no se pudo. */
    val verifiers: FactCheckRecheck? = null,
    val claims: List<ContrastClaim> = emptyList(),
    val citations: List<ContrastCitation> = emptyList(),
    val dropped: Int = 0,
    /** Medios que publican el mismo texto (un teletipo): juntos cuentan como una sola fuente. */
    val sameText: List<List<String>> = emptyList(),
    /** Medios que se encontraron en internet y entraron en el contraste. */
    val webCount: Int = 0,
    /** La búsqueda en internet falló (sin red o el buscador no respondió): solo tus fuentes. */
    val webFailed: Boolean = false,
    /** Países (ISO) de los medios encontrados en internet, en orden de aparición. */
    val webCountries: List<String> = emptyList(),
    /** País del artículo abierto según su idioma (el primer ámbito de búsqueda). */
    val homeCountry: String? = null,
    /** Qué IA redactó las frases; null si solo hay verificadores. */
    val origin: ExecutionTarget? = null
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
 * - Cada cita que devuelve la IA se busca en el texto del artículo; si no está, se descarta con su frase.
 */
object SourceContrastBuilder {

    const val MIN_SOURCES = 2
    const val MAX_SOURCES = 6
    const val MIN_QUOTE_WORDS = 5
    const val MAX_CLAIMS = 6
    const val MAX_CITATIONS_PER_CLAIM = 3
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

    /** Una cita de la respuesta que está de verdad en su medio, con el párrafo donde está. */
    private class Checked(val candidate: ContrastCandidate, val quote: String, val paragraph: String)

    /**
     * Lee la respuesta de la IA y se queda solo con lo que la app puede comprobar sin ella:
     * - cada cita tiene que estar palabra por palabra en el texto de su medio;
     * - la frase no puede traer cifras, nombres ni etiquetas que no estén en los párrafos citados, y en el
     *   mismo idioma tiene que hablar de lo mismo ([EvidenceCheck]);
     * - «coincide» necesita dos medios y que cada uno la respalde por sí solo;
     * - «difiere» necesita dos medios y no puede traer cifras: las versiones las dan las citas, para que la
     *   IA no pueda cambiar de medio un dato;
     * - «añade» tiene que venir de otro medio, no del artículo abierto ([ContrastCandidate.number] 1).
     *
     * Las citas se numeran desde [firstNumber]. Devuelve null si la respuesta no es el JSON pedido.
     */
    fun parse(
        rawResponse: String,
        candidates: List<ContrastCandidate>,
        outputLanguage: String,
        firstNumber: Int = 1
    ): CheckedClaims? {
        val cleaned = stripCodeFences(rawResponse).trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        val items = obj.optJSONArray("puntos")?.objects() ?: return null
        val byNumber = candidates.associateBy { it.number }
        val languages = candidates.associate { it.number to UnicodeTextTokenizer.detectLanguage(it.article.contentMarkdown) }
        val citations = mutableListOf<ContrastCitation>()

        fun numberOf(checked: Checked): Int {
            val key = QuoteMatcher.normalize(checked.quote)
            citations.firstOrNull { it.article.id == checked.candidate.article.id && QuoteMatcher.normalize(it.quote) == key }
                ?.let { return it.number }
            val number = firstNumber + citations.size
            citations += ContrastCitation(number, checked.candidate.sourceName, checked.quote, checked.candidate.article)
            return number
        }

        val claims = mutableListOf<ContrastClaim>()
        var dropped = 0
        for (item in items) {
            if (claims.size >= MAX_CLAIMS) break
            val text = item.optString("texto").trim()
            val kind = ClaimKind.fromJson(item.optString("tipo"))
            val quotes = item.optJSONArray("citas").objects().mapNotNull { checkedQuote(it, byNumber) }
                .distinctBy { it.candidate.number }.take(MAX_CITATIONS_PER_CLAIM)
            if (text.isBlank() || kind == null || !isBacked(kind, text, quotes, languages, outputLanguage)) {
                dropped++
                continue
            }
            claims += ContrastClaim(kind, text, quotes.map(::numberOf))
        }
        return CheckedClaims(claims, citations, dropped)
    }

    private fun checkedQuote(item: JSONObject, byNumber: Map<Int, ContrastCandidate>): Checked? {
        val candidate = byNumber[item.optInt("fuente", -1)] ?: return null
        val quote = item.optString("cita").trim().trim('"', '«', '»', '“', '”', '„').trim()
        val text = "${candidate.article.title}\n\n${candidate.article.contentMarkdown}"
        if (!QuoteMatcher.appearsIn(quote, text)) return null
        return Checked(candidate, quote, QuoteMatcher.paragraphOf(quote, text) ?: return null)
    }

    private fun isBacked(
        kind: ClaimKind,
        text: String,
        quotes: List<Checked>,
        languages: Map<Int, String>,
        outputLanguage: String
    ): Boolean {
        fun backedBy(among: List<Checked>): Boolean {
            val paragraphs = among.map { it.paragraph }
            val comparable = among.all { GroundingChecker.namesComparable(outputLanguage, languages[it.candidate.number].orEmpty()) }
            val sources = among.flatMap { listOf(it.candidate.sourceName, it.paragraph) }
            if (!GroundingChecker.check(text, sources, comparable, outputLanguage).isGrounded) return false
            val sameLanguage = among.all { languages[it.candidate.number] == outputLanguage.lowercase().take(2) }
            return !sameLanguage || EvidenceCheck.supports(text, paragraphs, among.map { EvidenceCheck.citedSentence(it.quote, it.paragraph) })
        }
        return when (kind) {
            ClaimKind.SHARED -> quotes.size >= MIN_SOURCES && quotes.all { backedBy(listOf(it)) }
            ClaimKind.DIFFERENT -> quotes.size >= MIN_SOURCES && text.none(Char::isDigit) && backedBy(quotes)
            ClaimKind.ADDED -> quotes.isNotEmpty() && quotes.none { it.candidate.number == 1 } && backedBy(quotes)
        }
    }

    /** Medios del contraste que publican el mismo texto, por nombre. */
    fun sameTextGroups(candidates: List<ContrastCandidate>): List<List<String>> {
        val names = candidates.associate { it.article.id to it.sourceName }
        return CoverageSignalsEngine.analyze(candidates.map { it.article }).sameText
            .map { group -> group.articleIds.mapNotNull(names::get).distinct() }
            .filter { it.size >= 2 }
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
