package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.ai.GroundingChecker
import dev.cpsaul.noticias.data.local.ArticleEntity
import java.net.URI

/**
 * Lo que la app ve al poner juntos los medios de «Cómo lo cuentan» (1.22.0), sin IA y sin veredicto:
 *
 * - [sameText]: medios que publican el mismo texto (casi palabra por palabra, normalmente un teletipo de
 *   agencia). Un verificador pide dos fuentes *independientes*: tres medios con el mismo teletipo son una.
 * - [figureDifferences]: la misma cosa contada con cifras distintas («12 Tote» frente a «15 Tote»), con la
 *   frase de cada medio y su hora. No dice cuál es la buena: la diferencia suele ser de hora.
 * - [origins]: país e idioma de cada medio, y si todos son del mismo país.
 */
data class CoverageSignals(
    val sameText: List<SameTextGroup>,
    val figureDifferences: List<FigureDifference>,
    val origins: Map<String, OutletOrigin>,
    /** Código del país si todos los medios con país conocido son de él (y hay al menos dos). */
    val singleCountry: String?
) {
    val isEmpty: Boolean get() = sameText.isEmpty() && figureDifferences.isEmpty() && origins.isEmpty()

    companion object {
        val EMPTY = CoverageSignals(emptyList(), emptyList(), emptyMap(), null)
    }
}

/** Artículos (ids) de medios distintos con el mismo texto; [agency] si alguno lo firma una agencia. */
data class SameTextGroup(val articleIds: List<String>, val agency: String?)

data class FigureMention(val articleId: String, val figure: String, val sentence: String, val publishedAt: Long)

/** [noun]: la palabra que acompaña a la cifra, tal como sale en el primer medio. */
data class FigureDifference(val noun: String, val mentions: List<FigureMention>)

/** [country]: código ISO de dos letras o null; [language]: es, de, en o null. */
data class OutletOrigin(val country: String?, val language: String?)

object CoverageSignalsEngine {

    /** Parecido de texto (Jaccard de grupos de 5 palabras) a partir del que es «el mismo texto». */
    const val SAME_TEXT_THRESHOLD = 0.45
    const val MAX_DIFFERENCES = 3

    fun analyze(
        articles: List<ArticleEntity>,
        profiles: List<OutletProfile> = emptyList()
    ): CoverageSignals {
        if (articles.size < 2) return CoverageSignals.EMPTY
        val origins = articles.associate { it.id to originOf(it, profiles) }
        val countries = origins.values.mapNotNull { it.country }
        val single = countries.distinct().singleOrNull()?.takeIf { countries.size >= 2 && countries.size == articles.size }
        return CoverageSignals(
            sameText = sameTextGroups(articles),
            figureDifferences = figureDifferences(articles),
            origins = origins,
            singleCountry = single
        )
    }

    // ── Mismo texto ──────────────────────────────────────────────────────────

    private fun shingles(text: String): Set<String> {
        val words = Regex("""[\p{L}\p{N}]+""").findAll(GroundingChecker.fold(TextReports.plainText(text)).take(4000))
            .map { it.value }.toList()
        if (words.size < 5) return emptySet()
        return (0..words.size - 5).map { words.subList(it, it + 5).joinToString(" ") }.toSet()
    }

    fun similarity(a: String, b: String): Double {
        val sa = shingles(a)
        val sb = shingles(b)
        if (sa.isEmpty() || sb.isEmpty()) return 0.0
        val inter = sa.count { it in sb }
        // Sobre el más corto: un medio puede añadir un párrafo propio al teletipo.
        return inter.toDouble() / minOf(sa.size, sb.size)
    }

    fun sameTextGroups(articles: List<ArticleEntity>): List<SameTextGroup> {
        val groups = mutableListOf<MutableList<ArticleEntity>>()
        articles.forEach { a ->
            val group = groups.firstOrNull { g -> g.any { similarity(it.contentMarkdown, a.contentMarkdown) >= SAME_TEXT_THRESHOLD } }
            if (group != null) group += a else groups += mutableListOf(a)
        }
        return groups.filter { it.size >= 2 }.map { g ->
            val agency = g.asSequence()
                .flatMap { TextReports.agenciesIn(TextReports.plainText(it.contentMarkdown), it.author).asSequence() }
                .firstOrNull { it != "agencias" }
            SameTextGroup(g.map { it.id }, agency)
        }
    }

    // ── Cifras que no coinciden ──────────────────────────────────────────────

    /** Una cifra seguida de la cosa que cuenta («12 muertos», «3.000 manifestantes», «15 Tote»). */
    private val figureNoun = Regex("""(?<![\d.,])(\d{1,3}(?:[.\s ]\d{3})+|\d+(?:[.,]\d+)?)\s+(?:de\s+)?(\p{L}{4,})""")

    /** Palabras que acompañan a cifras que cambian sin contradecirse (tiempo, orden, medidas sueltas). */
    private val skipNouns = setOf(
        "anos", "dias", "horas", "meses", "semanas", "minutos", "segundos", "jahre", "jahren", "tage", "tagen", "stunden",
        "monate", "monaten", "wochen", "minuten", "years", "days", "hours", "months", "weeks", "minutes", "uhr",
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre",
        "diciembre", "januar", "janner", "februar", "marz", "april", "juni", "juli", "august", "september", "oktober",
        "november", "dezember", "january", "february", "march", "june", "july", "october", "december",
        "millones", "millon", "milliarden", "millionen", "million", "billion", "millions", "euro", "euros", "prozent",
        "por", "per", "cent", "percent", "punto", "puntos", "prozentpunkte", "veces", "mal", "times", "grados", "grad",
        "kilometros", "kilometer", "metros", "meter", "plaza", "puesto", "platz", "jahrhundert", "siglo", "folge"
    )

    private fun mentionsIn(article: ArticleEntity): Map<String, Triple<String, String, String>> {
        val result = mutableMapOf<String, Triple<String, String, String>>()
        TextReports.sentencesOf(TextReports.plainText(article.contentMarkdown)).forEach { sentence ->
            figureNoun.findAll(sentence).forEach { m ->
                val raw = m.groupValues[1]
                val canonical = GroundingChecker.canonicalNumber(raw) ?: raw
                if (Regex("""^(19|20)\d\d$""").matches(canonical)) return@forEach
                val noun = GroundingChecker.fold(m.groupValues[2])
                if (noun in skipNouns) return@forEach
                // Primera vez que el medio cuenta esa cosa: es la cifra que da.
                result.putIfAbsent(noun, Triple(canonical, sentence, m.groupValues[2]))
            }
        }
        return result
    }

    fun figureDifferences(articles: List<ArticleEntity>): List<FigureDifference> {
        val perArticle = articles.associateWith(::mentionsIn)
        val nouns = perArticle.values.flatMap { it.keys }.groupingBy { it }.eachCount().filter { it.value >= 2 }.keys
        return nouns.mapNotNull { noun ->
            val mentions = perArticle.mapNotNull { (article, map) ->
                map[noun]?.let { (figure, sentence, _) -> FigureMention(article.id, figure, sentence, article.publishedAt) }
            }
            if (mentions.map { it.figure }.distinct().size < 2) null
            else FigureDifference(
                noun = perArticle.values.firstNotNullOf { it[noun]?.third },
                mentions = mentions.sortedBy { it.publishedAt }
            )
        }
            .sortedByDescending { it.mentions.size }
            .take(MAX_DIFFERENCES)
    }

    // ── País e idioma ────────────────────────────────────────────────────────

    private val tldCountry = mapOf(
        "at" to "AT", "de" to "DE", "es" to "ES", "ch" to "CH", "uk" to "GB", "fr" to "FR", "it" to "IT",
        "pt" to "PT", "ar" to "AR", "mx" to "MX", "cl" to "CL", "co" to "CO", "ie" to "IE", "be" to "BE", "nl" to "NL"
    )

    fun originOf(article: ArticleEntity, profiles: List<OutletProfile>): OutletOrigin {
        val profile = OutletProfiles.forUrl(profiles, article.url)
        val host = runCatching { URI(article.url.trim()).host }.getOrNull()?.lowercase()
        val country = profile?.country?.takeIf { it.length == 2 }?.uppercase()
            ?: host?.substringAfterLast('.')?.let(tldCountry::get)
        val language = profile?.language?.takeIf { it.isNotBlank() }
            ?: TextReports.guessLanguage(article.title + " " + article.contentMarkdown.take(1500)).takeIf { it != "und" }
        return OutletOrigin(country, language)
    }
}
