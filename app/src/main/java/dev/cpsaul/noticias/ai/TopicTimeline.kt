package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.remote.WebNewsSearch
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/** Una noticia de la línea temporal tal como se manda a la IA. */
data class TimelineItem(val sourceName: String, val date: String, val title: String, val text: String)

/**
 * Un hito: una noticia real, con su medio, su fecha de publicación y su enlace. Todo eso lo pone la app.
 * [sentence] y [quote] son de la IA y solo llegan si la app los comprobó en el texto de esa noticia; si no,
 * se enseña el titular del medio.
 */
data class TimelineEntry(
    val number: Int,
    val article: ArticleEntity,
    val sourceName: String,
    val isCurrent: Boolean,
    val sentence: String? = null,
    val quote: String? = null
)

data class TopicTimeline(
    val entries: List<TimelineEntry>,
    /** Noticias en las que la frase de la IA no se pudo comprobar y sale solo el titular. */
    val dropped: Int = 0,
    /** Falló la búsqueda en internet: solo tus fuentes. */
    val webFailed: Boolean = false,
    /** null si las frases no son de ninguna IA (falló o no respondió): solo titulares. */
    val origin: ExecutionTarget? = null
)

/**
 * «Contexto» (2.9.0, Saúl): noticias del mismo tema en una línea temporal. La app las busca, las baja y pone
 * medio, fecha y enlace; la IA solo resume cada una en una frase con su cita literal y dice cuáles no son del
 * tema. No puede añadir hitos, cambiar fechas ni unir unas noticias con otras.
 */
object TopicTimelineBuilder {

    /** Noticias como mucho, con la abierta. */
    const val MAX_ENTRIES = 8
    const val MIN_ENTRIES = 2

    /** Lo que cabe en el modelo del móvil, repartido entre las noticias. */
    const val TOTAL_CHARS = 6_800

    /** Ordena por fecha y elige: la abierta siempre, una por medio y día, y repartidas en el tiempo. */
    fun select(
        current: ArticleEntity,
        found: List<ArticleEntity>,
        sourceNameOf: (ArticleEntity) -> String,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TimelineEntry> {
        fun day(a: ArticleEntity) = Instant.ofEpochMilli(a.publishedAt).atZone(zone).toLocalDate()
        fun outletDay(a: ArticleEntity) = SourceContrastBuilder.outletKey(a, sourceNameOf(a)) to day(a)
        if (current.publishedAt <= 0L) return emptyList()
        val others = found
            .filter { it.id != current.id && it.publishedAt > 0L && it.url.trim() != current.url.trim() }
            .filter { sharesSpecificTerm(current, it) }
            .distinctBy { it.url.trim() }
            .sortedBy { it.publishedAt }
            .distinctBy(::outletDay)
            .distinctBy { QuoteMatcher.normalize(it.title) }
            // Lo que otros cuentan el mismo día es «Contrastar», no la historia del tema.
            .filter { day(it) != day(current) }
        if (others.isEmpty()) return emptyList()
        return (spread(others, MAX_ENTRIES - 1) + current).sortedBy { it.publishedAt }.mapIndexed { index, article ->
            TimelineEntry(index + 1, article, sourceNameOf(article).trim(), isCurrent = article.id == current.id)
        }
    }

    /** Palabras de instituciones: «Congreso» y «aprueba» también salen en una noticia de la FIFA. */
    private val institutions = setOf(
        "congreso", "senado", "gobierno", "parlamento", "consejo", "tribunal", "ministro", "ministra", "ministerio", "presidente", "presidenta",
        "regierung", "parlament", "nationalrat", "bundesrat", "bundestag", "gericht", "minister", "ministerin", "ministerium", "prasident", "prasidentin",
        "government", "congress", "senate", "parliament", "council", "court", "ministry", "president"
    )

    /**
     * Una noticia del mismo tema comparte con la abierta al menos una palabra del tema que no sea una
     * institución. Entre idiomas distintos no se puede comparar y decide la IA.
     */
    internal fun sharesSpecificTerm(current: ArticleEntity, other: ArticleEntity): Boolean {
        val terms = topicTerms(current).filter { it !in institutions }
        if (terms.isEmpty()) return true
        val language = UnicodeTextTokenizer.detectLanguage(current.contentMarkdown)
        if (UnicodeTextTokenizer.detectLanguage(other.contentMarkdown) != language) return true
        return WebNewsSearch.countKeywords(terms, "${other.title}\n${other.contentMarkdown}") >= 1
    }

    /** [max] elementos repartidos por la lista, con el primero y el último. */
    fun <T> spread(items: List<T>, max: Int): List<T> {
        if (items.size <= max) return items
        if (max <= 1) return items.take(max)
        return (0 until max).map { i -> items[i * (items.size - 1) / (max - 1)] }.distinct()
    }

    fun toPromptItems(entries: List<TimelineEntry>, topic: List<String>): List<TimelineItem> {
        val budget = TOTAL_CHARS / entries.size.coerceAtLeast(1)
        return entries.map { entry ->
            TimelineItem(
                sourceName = entry.sourceName,
                date = Instant.ofEpochMilli(entry.article.publishedAt).toString().take(10),
                title = entry.article.title,
                text = WebQuestions.excerpt(entry.article.contentMarkdown, topic, budget)
            )
        }
    }

    /**
     * Pone en cada noticia la frase de la IA si pasa las comprobaciones: cita literal de esa noticia, sin
     * cifras, nombres ni etiquetas que no estén en su párrafo o titular y, en el mismo idioma, hablando de lo
     * mismo. Quita las que la IA dice que son de otro tema. null si la respuesta no es el JSON pedido.
     */
    fun parse(raw: String, entries: List<TimelineEntry>, outputLanguage: String): TopicTimeline? {
        val obj = runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(raw.substring(start, end + 1))
        }.getOrNull()
        val array = obj?.optJSONArray("hitos") ?: return null
        val answers = (0 until array.length()).mapNotNull { array.optJSONObject(it) }.associateBy { it.optInt("noticia", -1) }
        var dropped = 0
        val kept = entries.mapNotNull { entry ->
            val answer = answers[entry.number] ?: return@mapNotNull entry
            if (!entry.isCurrent && !answer.optBoolean("mismo_tema", true)) return@mapNotNull null
            val checked = checkedSentence(answer, entry.article, outputLanguage)
            if (checked == null && answer.optString("texto").isNotBlank()) dropped++
            entry.copy(sentence = checked?.first, quote = checked?.second)
        }
        return TopicTimeline(kept.mapIndexed { index, entry -> entry.copy(number = index + 1) }, dropped)
    }

    private fun checkedSentence(answer: JSONObject, article: ArticleEntity, outputLanguage: String): Pair<String, String>? {
        val text = answer.optString("texto").trim()
        val quote = answer.optString("cita").trim().trim('"', '«', '»', '“', '”', '„').trim()
        if (text.isBlank() || !QuoteMatcher.appearsIn(quote, article.contentMarkdown)) return null
        val paragraph = QuoteMatcher.paragraphOf(quote, article.contentMarkdown) ?: return null
        val language = UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        val evidence = listOf(article.title, paragraph)
        val comparable = GroundingChecker.namesComparable(outputLanguage, language)
        if (!GroundingChecker.check(text, evidence, comparable, outputLanguage).isGrounded) return null
        if (language == outputLanguage.lowercase().take(2) && !EvidenceCheck.supports(text, evidence, listOf(EvidenceCheck.citedSentence(quote, paragraph)))) return null
        return text to quote
    }

    /**
     * De qué va la noticia, para buscar otras: las palabras del titular que más se repiten en el texto. Los
     * verbos del titular casi nunca se repiten; el nombre de una ley, un lugar o una persona, sí.
     */
    fun topicTerms(article: ArticleEntity, max: Int = 3): List<String> {
        val words = WebNewsSearch.keywords(article.title).filter { it.length >= 4 && it.any(Char::isLetter) }
        val names = WebNewsSearch.names(article.title).toSet()
        val body = GroundingChecker.fold(article.contentMarkdown)
        return words.sortedWith(
            compareByDescending<String> { word -> Regex("""\b${Regex.escape(word)}""").findAll(body).count() + if (word in names) 1 else 0 }
                .thenByDescending { it.length }
        ).take(max)
    }
}
