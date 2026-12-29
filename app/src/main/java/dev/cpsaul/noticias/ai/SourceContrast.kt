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

/** Para qué eligió la IA la cita de otro medio. */
enum class ViewKind(val jsonKey: String) {
    /** Da otra versión de algo que dice el artículo abierto: se enseñan las dos frases, sin decir quién acierta. */
    OPPOSES("contrapone"),

    /** Cuenta algo que no está en el artículo abierto. */
    ENRICHES("amplia");

    companion object {
        fun fromJson(key: String): ViewKind? {
            val clean = GroundingChecker.fold(key.trim())
            return entries.firstOrNull { it.jsonKey == clean }
        }
    }
}

/**
 * Lo que dice otro medio, con sus palabras. [quote] es una frase entera de su texto y [here], la del artículo
 * abierto a la que se contrapone. Sin [kind] ni [quote] es solo su titular con el enlace.
 */
data class OutletView(
    val number: Int,
    val sourceName: String,
    val article: ArticleEntity,
    val kind: ViewKind? = null,
    val quote: String? = null,
    val here: String? = null
)

/** Lo que queda de la respuesta de la IA después de comprobarla. */
data class CheckedViews(
    val views: List<OutletView>,
    /** Citas que se quitaron porque no están en el texto de su medio. */
    val dropped: Int
)

/**
 * «Contrastar» (2.9.0, Saúl): primero los verificadores ([verifiers], sin IA) y después las visiones de otros
 * medios con sus propias palabras. La IA no redacta nada: solo elige qué frases de cada medio se enseñan.
 */
data class SourceContrast(
    /** null mientras se consulta a los verificadores o si no se pudo. */
    val verifiers: FactCheckRecheck? = null,
    val views: List<OutletView> = emptyList(),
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
    /** Qué IA eligió las citas; null si solo hay verificadores y titulares. */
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
 * - La IA solo elige citas. Cada una se busca en el texto de su medio; si no está, se descarta.
 * - Los medios sin cita quedan con su titular y su enlace: eso no depende de la IA.
 */
object SourceContrastBuilder {

    const val MIN_SOURCES = 2
    const val MAX_SOURCES = 6
    const val MIN_QUOTE_WORDS = 5
    const val MAX_VIEWS = 6
    const val MAX_VIEWS_PER_OUTLET = 2

    /** Una frase más larga se enseña solo con el trozo elegido, entre puntos suspensivos. */
    private const val MAX_SENTENCE_CHARS = 420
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

    /** Los otros medios con su titular y su enlace, sin IA. */
    fun headlines(candidates: List<ContrastCandidate>, firstNumber: Int = 1): List<OutletView> =
        candidates.filter { it.number != 1 }.mapIndexed { index, it -> OutletView(firstNumber + index, it.sourceName, it.article) }

    /**
     * Lee qué citas eligió la IA y se queda con las que están palabra por palabra en el texto de su medio, que
     * no puede ser el abierto ([ContrastCandidate.number] 1). Todo lo demás que escriba la IA no se lee.
     *
     * - La cita se enseña con su frase entera, para que un recorte no le cambie el sentido.
     * - «contrapone» necesita también la frase del artículo abierto, literal y sobre lo mismo; si no, la cita
     *   queda como «amplia».
     * - Los medios sin cita van al final con su titular.
     *
     * Se numeran desde [firstNumber]. Devuelve null si la respuesta no es el JSON pedido.
     */
    fun parse(rawResponse: String, candidates: List<ContrastCandidate>, firstNumber: Int = 1): CheckedViews? {
        val cleaned = stripCodeFences(rawResponse).trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        val items = obj.optJSONArray("visiones")?.objects() ?: return null
        val open = candidates.firstOrNull { it.number == 1 }
        val others = candidates.filter { it.number != 1 }.associateBy { it.number }
        var dropped = 0
        val chosen = items.mapNotNull { item ->
            val candidate = others[item.optInt("fuente", -1)]
            val quote = candidate?.let { literalSentence(item.optString("cita"), it.article) }
            if (candidate == null || quote == null) {
                dropped++
                return@mapNotNull null
            }
            // Lo mismo que ya dice el artículo abierto no añade nada.
            if (open != null && QuoteMatcher.appearsIn(quote, open.article)) return@mapNotNull null
            val here = open?.takeIf { ViewKind.fromJson(item.optString("tipo")) == ViewKind.OPPOSES }
                ?.let { literalSentence(item.optString("aqui"), it.article) }
                ?.takeIf { comparable(it, quote, open.article, candidate.article) }
            OutletView(0, candidate.sourceName, candidate.article, if (here != null) ViewKind.OPPOSES else ViewKind.ENRICHES, quote, here)
        }.distinctBy { it.article.id to QuoteMatcher.normalize(it.quote.orEmpty()) }
            .groupBy { it.article.id }.values.flatMap { it.take(MAX_VIEWS_PER_OUTLET) }
            .take(MAX_VIEWS)
            .sortedBy { it.kind }
        val quoted = chosen.map { it.article.id }.toSet()
        val rest = headlines(candidates).filter { it.article.id !in quoted }
        return CheckedViews((chosen + rest).mapIndexed { index, view -> view.copy(number = firstNumber + index) }, dropped)
    }

    /** La frase entera de [article] donde está [rawQuote], o null si no está literal en su texto. */
    private fun literalSentence(rawQuote: String, article: ArticleEntity): String? {
        val quote = rawQuote.trim().trim('"', '«', '»', '“', '”', '„').trim()
        if (!QuoteMatcher.appearsIn(quote, article.contentMarkdown)) return null
        val paragraph = QuoteMatcher.paragraphOf(quote, article.contentMarkdown) ?: return null
        val sentence = plainText(EvidenceCheck.citedSentence(quote, paragraph))
        return if (sentence.length <= MAX_SENTENCE_CHARS) sentence else "… $quote …"
    }

    /** En el mismo idioma, dos frases que se contraponen comparten al menos una palabra. */
    private fun comparable(here: String, quote: String, open: ArticleEntity, other: ArticleEntity): Boolean {
        val same = UnicodeTextTokenizer.detectLanguage(open.contentMarkdown) == UnicodeTextTokenizer.detectLanguage(other.contentMarkdown)
        return !same || EvidenceCheck.shareWords(here, quote)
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
