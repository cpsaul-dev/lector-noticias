package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Lo que el lector enseña de una historia alrededor del artículo abierto (1.15.0), sin IA:
 *
 * - [coverage]: el mismo suceso contado por otros medios en los mismos días, un artículo por medio
 *   y el abierto primero. Solo si hay al menos dos medios. Es una comparación de titulares y
 *   enfoques; la app no dice quién tiene razón (P3: sin veredicto cuando no toca).
 * - [chronology]: la misma noticia a lo largo de los días, de la más antigua a la más nueva. Solo si
 *   abarca al menos dos días distintos.
 */
data class StoryContext(
    val coverage: List<ArticleEntity>,
    val chronology: List<ArticleEntity>
) {
    companion object {
        val EMPTY = StoryContext(emptyList(), emptyList())
    }
}

object StoryThreads {

    /** Hasta dónde se buscan antecedentes y continuaciones de la noticia. */
    const val WINDOW_DAYS = 21L

    /** Lo que cuenta como «los mismos días» para comparar medios. */
    const val COVERAGE_HOURS = 48L

    const val MAX_COVERAGE = 8
    const val MAX_CHRONOLOGY = 14

    /** Artículos por día como mucho en la cronología (de medios distintos si se puede). */
    const val MAX_PER_DAY = 2

    /** El mismo umbral que el agrupado de la Portada (VisualStoryClusterer). */
    const val SIMILARITY_THRESHOLD = 0.28

    private const val DAY_MS = 24L * 60 * 60 * 1000

    private val stopWords = setOf(
        // es
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "en", "y", "a", "por", "para", "con", "se",
        "su", "sus", "al", "es", "que", "lo", "como", "más", "pero", "sobre", "este", "esta", "tras", "entre", "sin",
        "han", "ha", "ser", "fue", "son", "hoy", "año", "años",
        // en
        "the", "of", "in", "and", "to", "for", "on", "with", "at", "by", "from", "is", "are", "that", "this", "was",
        "has", "have", "after", "over", "new", "says",
        // de
        "der", "die", "das", "und", "den", "dem", "des", "ein", "eine", "einer", "eines", "einem", "einen", "ist",
        "sind", "mit", "von", "für", "auf", "auch", "nicht", "sich", "bei", "nach", "aus", "wie", "wird", "werden",
        "hat", "haben", "zum", "zur", "über", "noch", "nur", "oder", "aber", "vor", "mehr", "jahr", "jahre", "heute"
    )

    /**
     * [outletOf] da la clave del medio (un dominio): dos secciones del mismo periódico son un solo
     * medio. [excludeIds] son artículos que no entran (recetas, opinión cuando se lee noticia…).
     */
    fun contextFor(
        current: ArticleEntity,
        articles: List<ArticleEntity>,
        outletOf: (ArticleEntity) -> String,
        excludeIds: Set<String> = emptySet(),
        zone: ZoneId = ZoneId.systemDefault()
    ): StoryContext {
        val related = relatedTo(current, articles, excludeIds)
        if (related.isEmpty()) return StoryContext.EMPTY
        return StoryContext(
            coverage = coverage(current, related, outletOf),
            chronology = chronology(current, related, outletOf, zone)
        )
    }

    /** Artículos del mismo suceso que [current] (sin él), por parecido de titular y entradilla. */
    fun relatedTo(
        current: ArticleEntity,
        articles: List<ArticleEntity>,
        excludeIds: Set<String> = emptySet()
    ): List<ArticleEntity> {
        val window = WINDOW_DAYS * DAY_MS
        val currentUrl = current.url.trim()
        val pool = articles.filter { a ->
            a.id != current.id && a.id !in excludeIds &&
                (currentUrl.isEmpty() || a.url.trim() != currentUrl) &&
                (current.publishedAt <= 0L || a.publishedAt <= 0L || abs(a.publishedAt - current.publishedAt) <= window)
        }
        if (pool.isEmpty()) return emptyList()
        val docs = listOf(current) + pool
        val tf = docs.map { tokenize("${it.title} ${it.title} ${it.contentMarkdown.take(400)}") }
        val df = HashMap<String, Int>()
        tf.forEach { terms -> terms.keys.forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = docs.size.toDouble()
        val vectors = tf.map { terms ->
            terms.mapValues { (term, count) -> count * (ln((n + 1.0) / ((df[term] ?: 1) + 1.0)) + 1.0) }
        }
        val anchor = vectors.first()
        if (anchor.isEmpty()) return emptyList()
        return pool.indices
            .filter { i -> cosine(anchor, vectors[i + 1]) >= SIMILARITY_THRESHOLD }
            .map { pool[it] }
            .distinctBy { it.url.trim().ifEmpty { it.id } }
    }

    internal fun coverage(
        current: ArticleEntity,
        related: List<ArticleEntity>,
        outletOf: (ArticleEntity) -> String
    ): List<ArticleEntity> {
        val span = COVERAGE_HOURS * 60 * 60 * 1000
        val currentOutlet = outletOf(current)
        val sameDays = related.filter { current.publishedAt <= 0L || it.publishedAt <= 0L || abs(it.publishedAt - current.publishedAt) <= span }
        val others = sameDays
            .filter { outletOf(it) != currentOutlet && outletOf(it).isNotBlank() }
            .groupBy(outletOf)
            .values
            .map { list -> list.minBy { abs(it.publishedAt - current.publishedAt) } }
            .sortedByDescending { it.publishedAt }
        if (others.isEmpty()) return emptyList()
        return (listOf(current) + others).take(MAX_COVERAGE)
    }

    internal fun chronology(
        current: ArticleEntity,
        related: List<ArticleEntity>,
        outletOf: (ArticleEntity) -> String,
        zone: ZoneId
    ): List<ArticleEntity> {
        val dayOf: (ArticleEntity) -> LocalDate = { Instant.ofEpochMilli(it.publishedAt).atZone(zone).toLocalDate() }
        val dated = (related + current).filter { it.publishedAt > 0L }
        if (dated.map(dayOf).distinct().size < 2) return emptyList()
        val perDay = dated.groupBy(dayOf).toSortedMap().values.flatMap { day ->
            // El abierto siempre entra en su día; los demás, uno por medio, hasta [MAX_PER_DAY].
            val ordered = day.sortedWith(compareByDescending<ArticleEntity> { it.id == current.id }.thenBy { it.publishedAt })
            val picked = mutableListOf<ArticleEntity>()
            val outlets = mutableSetOf<String>()
            for (a in ordered) {
                if (picked.size >= MAX_PER_DAY) break
                if (a.id != current.id && !outlets.add(outletOf(a))) continue
                if (a.id == current.id) outlets.add(outletOf(a))
                picked += a
            }
            picked.sortedBy { it.publishedAt }
        }
        if (perDay.size <= MAX_CHRONOLOGY) return perDay
        // Muchos días: se quedan los más cercanos al artículo abierto, siempre con él dentro.
        val idx = perDay.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val from = (idx - MAX_CHRONOLOGY / 2).coerceIn(0, perDay.size - MAX_CHRONOLOGY)
        return perDay.subList(from, from + MAX_CHRONOLOGY)
    }

    internal fun tokenize(text: String): Map<String, Int> {
        val counts = HashMap<String, Int>()
        Regex("""[\p{L}\p{N}]{3,}""").findAll(text.lowercase()).forEach { m ->
            val w = m.value
            if (w !in stopWords && !w.all { it.isDigit() }) counts[w] = (counts[w] ?: 0) + 1
        }
        return counts
    }

    private fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        for ((k, v) in a) {
            val bv = b[k] ?: continue
            dot += v * bv
        }
        if (dot == 0.0) return 0.0
        val na = sqrt(a.values.sumOf { it * it })
        val nb = sqrt(b.values.sumOf { it * it })
        return if (na == 0.0 || nb == 0.0) 0.0 else dot / (na * nb)
    }
}
