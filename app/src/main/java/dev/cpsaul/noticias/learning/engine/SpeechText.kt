package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Un trozo de frase tal como se le pasa a la voz: el texto ya preparado para leerse ([text]) y,
 * para cada letra de ese texto, de qué parte de la frase original sale. Así el resaltado de la
 * palabra que suena sigue marcando la frase que se ve, aunque la voz diga «zum Beispiel» donde
 * pone «z. B.».
 */
class SpeechPart(
    val text: String,
    private val sourceStarts: IntArray,
    private val sourceEnds: IntArray,
    /** Silencio después de este trozo, en milisegundos (0 en el último: la pausa entre frases va aparte). */
    val pauseAfterMs: Long
) {
    /** Posiciones en la frase original de lo que la voz dice entre [start] y [end] de [text]. */
    fun sourceRange(start: Int, end: Int): IntRange? {
        if (start < 0 || end > text.length || start >= end) return null
        val from = sourceStarts[start]
        val to = sourceEnds[end - 1]
        return if (from < to) from until to else null
    }
}

/**
 * Prepara el texto de una frase para la voz del sistema (sin IA, sin red):
 * - Normaliza abreviaturas, siglas y cifras que las voces leen mal en alemán y en español.
 * - La parte en trozos donde la puntuación pide una pausa clara (punto y coma, dos puntos, rayas,
 *   paréntesis). Las comas se dejan a la voz, que ya hace la pausa con la entonación de seguir.
 * - Dice cuánto silencio va después de cada frase según cómo acaba y si cierra un párrafo.
 */
object SpeechText {

    const val SEMICOLON_PAUSE_MS = 320L
    const val COLON_PAUSE_MS = 260L
    const val DASH_PAUSE_MS = 220L
    const val PAREN_PAUSE_MS = 200L

    const val SENTENCE_PAUSE_MS = 800L
    const val QUESTION_PAUSE_MS = 900L
    const val ELLIPSIS_PAUSE_MS = 1_000L
    const val HEADING_PAUSE_MS = 1_000L
    const val PARAGRAPH_PAUSE_MS = 1_300L

    /** Un trozo de menos palabras que esto se une al de al lado: una pausa tras dos palabras suena rota. */
    private const val MIN_PART_WORDS = 3

    // ---------- Pausas entre frases ----------

    /**
     * Silencio después de una frase en la lectura normal: más largo tras una pregunta, unos puntos
     * suspensivos o un título (sin punto), y más aún si la frase cierra un párrafo.
     */
    fun pauseAfterSentence(sentence: String, endsParagraph: Boolean): Long {
        val t = sentence.trimEnd().trimEnd('"', '\'', '»', '«', '“', '”', '’', ')', ']')
        val byPunctuation = when {
            t.endsWith("…") || t.endsWith("...") -> ELLIPSIS_PAUSE_MS
            t.endsWith("?") || t.endsWith("!") -> QUESTION_PAUSE_MS
            t.endsWith(".") || t.endsWith(";") || t.endsWith(":") -> SENTENCE_PAUSE_MS
            t.isEmpty() -> SENTENCE_PAUSE_MS
            else -> HEADING_PAUSE_MS
        }
        return if (endsParagraph) maxOf(byPunctuation, PARAGRAPH_PAUSE_MS) else byPunctuation
    }

    /** Párrafo de una frase por su id `s_<párrafo>_<frase>`; null si el id no sigue ese formato. */
    fun paragraphOf(sentenceId: String): Int? =
        Regex("""^s_(\d+)_\d+$""").matchEntire(sentenceId)?.groupValues?.get(1)?.toIntOrNull()

    /** true si la frase [currentId] es la última de su párrafo (la siguiente es de otro). */
    fun endsParagraph(currentId: String, nextId: String?): Boolean {
        if (nextId == null) return false
        val a = paragraphOf(currentId) ?: return false
        val b = paragraphOf(nextId) ?: return false
        return a != b
    }

    // ---------- Trozos con pausa dentro de la frase ----------

    /** Prepara [sentence] para la voz en [langCode]: normalizada y en trozos con su pausa. */
    fun prepare(sentence: String, langCode: String): List<SpeechPart> {
        if (sentence.isBlank()) return emptyList()
        val pieces = splitPoints(sentence)
        return pieces.mapIndexed { i, (range, pause) ->
            val normalized = normalize(sentence, langCode, range)
            SpeechPart(
                text = normalized.text,
                sourceStarts = normalized.starts,
                sourceEnds = normalized.ends,
                pauseAfterMs = if (i == pieces.lastIndex) 0L else pause
            )
        }.filter { it.text.isNotBlank() }
    }

    /** Todo el texto normalizado de una vez (palabra o frase suelta, sin trozos), para el dictado. */
    fun normalizeForSpeech(text: String, langCode: String): String =
        normalize(text, langCode, text.indices).text

    /** Rangos de la frase en los que se corta y la pausa que va tras cada uno. */
    private fun splitPoints(s: String): List<Pair<IntRange, Long>> {
        val cuts = mutableListOf<Pair<Int, Long>>() // posición donde empieza el trozo siguiente, pausa
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val next = s.getOrNull(i + 1)
            val prev = s.getOrNull(i - 1)
            when {
                c == ';' && (next == null || next.isWhitespace()) -> cuts += (i + 1) to SEMICOLON_PAUSE_MS
                c == ':' && next != null && next.isWhitespace() && prev != null && !prev.isDigit() ->
                    cuts += (i + 1) to COLON_PAUSE_MS
                (c == '–' || c == '—' || c == '-') && prev == ' ' && next == ' ' -> {
                    cuts += i to DASH_PAUSE_MS // el guion va al trozo siguiente, la voz no lo lee
                }
                c == '(' && i > 0 -> cuts += i to PAREN_PAUSE_MS
                c == ')' && next != null && next.isWhitespace() -> cuts += (i + 1) to PAREN_PAUSE_MS
            }
            i++
        }
        val ranges = mutableListOf<Pair<IntRange, Long>>()
        var start = 0
        for ((cut, pause) in cuts.sortedBy { it.first }) {
            if (cut <= start || cut >= s.length) continue
            ranges += (start until cut) to pause
            start = cut
        }
        ranges += (start until s.length) to 0L
        return mergeShort(s, ranges)
    }

    /** Une los trozos de menos de [MIN_PART_WORDS] palabras con el siguiente (o el anterior si es el último). */
    private fun mergeShort(s: String, ranges: List<Pair<IntRange, Long>>): List<Pair<IntRange, Long>> {
        if (ranges.size <= 1) return ranges
        val out = ranges.toMutableList()
        var i = 0
        while (i < out.size && out.size > 1) {
            val (range, _) = out[i]
            if (wordCount(s.substring(range.first, range.last + 1)) >= MIN_PART_WORDS) {
                i++
                continue
            }
            if (i + 1 < out.size) {
                val (nextRange, nextPause) = out[i + 1]
                out[i] = (range.first..nextRange.last) to nextPause
                out.removeAt(i + 1)
            } else {
                val (prevRange, _) = out[i - 1]
                out[i - 1] = (prevRange.first..range.last) to 0L
                out.removeAt(i)
            }
        }
        return out
    }

    private fun wordCount(t: String): Int = t.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }

    // ---------- Normalización ----------

    private class Normalized(val text: String, val starts: IntArray, val ends: IntArray)

    private data class Rule(val regex: Regex, val replace: (MatchResult) -> String)

    private data class Replacement(val start: Int, val end: Int, val text: String)

    /** Normaliza el trozo [range] de [s]; las posiciones de vuelta son de [s] entero. */
    private fun normalize(s: String, langCode: String, range: IntRange): Normalized {
        val sub = s.substring(range.first, range.last + 1)
        val lang = Locale.forLanguageTag(langCode).language
        val replacements = findReplacements(sub, lang)
        val sb = StringBuilder()
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        var pos = 0
        fun copy(until: Int) {
            while (pos < until) {
                sb.append(sub[pos])
                starts += range.first + pos
                ends += range.first + pos + 1
                pos++
            }
        }
        for (r in replacements) {
            copy(r.start)
            for (ch in r.text) {
                sb.append(ch)
                starts += range.first + r.start
                ends += range.first + r.end
            }
            pos = r.end
        }
        copy(sub.length)
        val text = sb.toString()
        return Normalized(text, starts.toIntArray(), ends.toIntArray())
    }

    private fun findReplacements(s: String, lang: String): List<Replacement> {
        val rules = when (lang) {
            "de" -> GERMAN_RULES
            "es" -> SPANISH_RULES
            else -> COMMON_RULES
        }
        val found = mutableListOf<Replacement>()
        for (rule in rules) {
            for (m in rule.regex.findAll(s)) {
                val text = rule.replace(m)
                if (text == m.value) continue
                found += Replacement(m.range.first, m.range.last + 1, text)
            }
        }
        // Sin solapes: gana la que empieza antes y, a igualdad, la más larga (o la de la regla anterior).
        val chosen = mutableListOf<Replacement>()
        var lastEnd = -1
        for (r in found.sortedWith(compareBy<Replacement> { it.start }.thenByDescending { it.end - it.start })) {
            if (r.start >= lastEnd) {
                chosen += r
                lastEnd = r.end
            }
        }
        return chosen
    }

    /** Delante de una abreviatura o sigla no puede haber una letra o cifra pegada. */
    private const val B = """(?<![\p{L}\p{N}])"""

    /** Detrás de una sigla no puede haber otra letra o cifra pegada. */
    private const val E = """(?![\p{L}\p{N}])"""

    private fun abbr(pattern: String, replacement: String, ignoreCase: Boolean = false): Rule {
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        return Rule(Regex(B + pattern, options)) { replacement }
    }

    private fun word(token: String, replacement: String): Rule = Rule(Regex(B + Regex.escape(token) + E)) { replacement }

    private val GERMAN_LETTERS = mapOf(
        'A' to "A", 'B' to "Be", 'C' to "Ze", 'D' to "De", 'E' to "E", 'F' to "Eff", 'G' to "Ge", 'H' to "Ha",
        'I' to "I", 'J' to "Jott", 'K' to "Ka", 'L' to "Ell", 'M' to "Emm", 'N' to "Enn", 'O' to "O", 'P' to "Pe",
        'Q' to "Ku", 'R' to "Err", 'S' to "Ess", 'T' to "Te", 'U' to "U", 'V' to "Vau", 'W' to "We", 'X' to "Ix",
        'Y' to "Ypsilon", 'Z' to "Zett", 'Ä' to "Ä", 'Ö' to "Ö", 'Ü' to "Ü"
    )

    private val SPANISH_LETTERS = mapOf(
        'A' to "a", 'B' to "be", 'C' to "ce", 'D' to "de", 'E' to "e", 'F' to "efe", 'G' to "ge", 'H' to "hache",
        'I' to "i", 'J' to "jota", 'K' to "ka", 'L' to "ele", 'M' to "eme", 'N' to "ene", 'Ñ' to "eñe", 'O' to "o",
        'P' to "pe", 'Q' to "cu", 'R' to "erre", 'S' to "ese", 'T' to "te", 'U' to "u", 'V' to "uve",
        'W' to "uve doble", 'X' to "equis", 'Y' to "i griega", 'Z' to "zeta"
    )

    /** «ÖVP» → «Ö Vau Pe»: cada letra por su nombre, para que la voz no intente leerla como palabra. */
    internal fun spell(acronym: String, lang: String): String {
        val names = if (lang == "es") SPANISH_LETTERS else GERMAN_LETTERS
        return acronym.uppercase(Locale.ROOT).map { names[it] ?: it.toString() }.joinToString(" ")
    }

    private const val VOWELS = "AEIOUÄÖÜÁÉÍÓÚY"
    private val ROMAN = Regex("^[IVXLCDM]+$")

    /**
     * Siglas en mayúsculas que no están en la lista: sin vocales se deletrean (DGT, CNMV, KV);
     * con vocales y 5 letras o más son palabras gritadas (COVID, BREAKING) y se leen como palabra.
     */
    private fun capsRule(lang: String) = Rule(Regex("""$B(\p{Lu}{2,})$E""")) { m ->
        val t = m.value
        when {
            ROMAN.matches(t) -> t // siglo XX, Karl IV
            t.none { it in VOWELS } && t.length <= 5 -> spell(t, lang)
            t.length >= 5 && t.any { it in VOWELS } -> t.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> t
        }
    }

    /** Reglas para cualquier idioma: separadores de miles con espacio fino y barras entre palabras. */
    private val COMMON_RULES: List<Rule> = listOf(
        // «1 500» con espacio duro: la voz lo leería como «uno quinientos».
        Rule(Regex("""(?<=\d)[  ](?=\d{3}(?!\d))""")) { "" },
        // «und/oder», «y/o»: la barra entre palabras no se lee.
        Rule(Regex("""(?<=\p{L})/(?=\p{L})""")) { " " },
        // La raya de un inciso no se lee: la pausa ya la pone el corte en trozos.
        Rule(Regex("""(?:(?<=\s)|^)[–—](?=\s)|(?<=\s)-(?=\s)""")) { " " },
        // Viñetas y separadores que algunas voces leen en voz alta.
        Rule(Regex("""[•·|]""")) { " " }
    )

    private val GERMAN_RULES: List<Rule> = listOf(
        abbr("""z\.\s?B\.""", "zum Beispiel", ignoreCase = true),
        abbr("""d\.\s?h\.""", "das heißt", ignoreCase = true),
        abbr("""u\.\s?a\.""", "unter anderem"),
        abbr("""u\.\s?U\.""", "unter Umständen"),
        abbr("""o\.\s?Ä\.""", "oder Ähnliches"),
        abbr("""v\.\s?a\.""", "vor allem"),
        abbr("""bzw\.""", "beziehungsweise"),
        abbr("""ca\.""", "circa"),
        abbr("""Nr\.""", "Nummer"),
        abbr("""Mio\.?$E""", "Millionen"),
        abbr("""Mrd\.?$E""", "Milliarden"),
        abbr("""Tsd\.""", "Tausend"),
        abbr("""Dr\.""", "Doktor"),
        abbr("""Prof\.""", "Professor"),
        abbr("""Mag\.""", "Magister"),
        abbr("""Ing\.""", "Ingenieur"),
        abbr("""Bgm\.""", "Bürgermeister"),
        abbr("""Hr\.""", "Herr"),
        abbr("""St\.(?=\s\p{Lu})""", "Sankt"),
        abbr("""usw\.""", "und so weiter"),
        abbr("""inkl\.""", "inklusive"),
        abbr("""exkl\.""", "exklusive"),
        abbr("""evtl\.""", "eventuell"),
        abbr("""ggf\.""", "gegebenenfalls"),
        abbr("""vgl\.""", "vergleiche"),
        abbr("""sog\.""", "sogenannte"),
        abbr("""bzgl\.""", "bezüglich"),
        abbr("""Abs\.""", "Absatz"),
        abbr("""Jh\.""", "Jahrhundert"),
        abbr("""Std\.""", "Stunden"),
        abbr("""km/h""", "Kilometer pro Stunde"),
        abbr("""EUR$E""", "Euro"),
        Rule(Regex("""§§\s?""")) { "Paragrafen " },
        Rule(Regex("""§\s?""")) { "Paragraf " },
        // «14.30 Uhr» → «14 Uhr 30»; «14.00 Uhr» → «14 Uhr».
        Rule(Regex("""$B(\d{1,2})[.:](\d{2})\s?Uhr$E""")) { m ->
            val (h, min) = m.destructured
            if (min == "00") "$h Uhr" else "$h Uhr $min"
        },
        // «2020–2024», «10–15 Grad» → «2020 bis 2024».
        Rule(Regex("""(?<=\d)\s?–\s?(?=\d)""")) { " bis " },
        Rule(Regex("""(?<=$B\d{4})-(?=\d{4}$E)""")) { " bis " },
        // Siglas de la prensa austriaca y alemana.
        word("LH", "Landeshauptmann"),
        word("NEOS", "Neos"),
        word("NATO", "Nato"),
        word("UNO", "Uno"),
        word("UNESCO", "Unesco"),
        word("COVID", "Covid"),
        word("AfD", spell("AfD", "de")),
        word("ÖVP", spell("ÖVP", "de")),
        word("SPÖ", spell("SPÖ", "de")),
        word("FPÖ", spell("FPÖ", "de")),
        word("ÖGB", spell("ÖGB", "de")),
        word("ÖBB", spell("ÖBB", "de")),
        word("ORF", spell("ORF", "de")),
        word("AMS", spell("AMS", "de")),
        word("EU", spell("EU", "de")),
        word("EZB", spell("EZB", "de")),
        word("USA", spell("USA", "de")),
        word("WHO", spell("WHO", "de")),
        word("KI", spell("KI", "de")),
        word("OGH", spell("OGH", "de")),
        word("VfGH", spell("VfGH", "de")),
        word("VwGH", spell("VwGH", "de")),
        word("ÖAMTC", spell("ÖAMTC", "de")),
        word("WKO", spell("WKO", "de")),
        word("SPD", spell("SPD", "de")),
        word("CDU", spell("CDU", "de")),
        word("CSU", spell("CSU", "de")),
        word("FDP", spell("FDP", "de")),
        capsRule("de")
    ) + COMMON_RULES

    private val SPANISH_RULES: List<Rule> = listOf(
        abbr("""EE\.\s?UU\.""", "Estados Unidos"),
        abbr("""EEUU$E""", "Estados Unidos"),
        abbr("""CC\.\s?AA\.""", "comunidades autónomas"),
        abbr("""FF\.\s?AA\.""", "Fuerzas Armadas"),
        abbr("""JJ\.\s?OO\.""", "Juegos Olímpicos"),
        abbr("""RR\.\s?HH\.""", "recursos humanos"),
        abbr("""p\.\s?ej\.""", "por ejemplo"),
        abbr("""a\.\s?C\.""", "antes de Cristo"),
        abbr("""d\.\s?C\.""", "después de Cristo"),
        abbr("""etc\.""", "etcétera"),
        abbr("""Sres\.""", "señores"),
        abbr("""Sra\.""", "señora"),
        abbr("""Sr\.""", "señor"),
        abbr("""Dra\.""", "doctora"),
        abbr("""Dr\.""", "doctor"),
        abbr("""Uds\.""", "ustedes"),
        abbr("""Ud\.""", "usted"),
        abbr("""aprox\.""", "aproximadamente"),
        abbr("""núm\.""", "número", ignoreCase = true),
        abbr("""n\.?\s?º""", "número", ignoreCase = true),
        abbr("""pág\.""", "página", ignoreCase = true),
        abbr("""art\.""", "artículo", ignoreCase = true),
        abbr("""avda\.""", "avenida", ignoreCase = true),
        abbr("""mill\.""", "millones"),
        abbr("""M€""", "millones de euros"),
        abbr("""km/h""", "kilómetros por hora"),
        abbr("""EUR$E""", "euros"),
        // «14.30 h», «14:30 horas» → «14:30 horas» (la voz dice «catorce treinta»).
        Rule(Regex("""$B(\d{1,2})[.:](\d{2})\s?(h|horas)$E""")) { m ->
            val (h, min) = m.destructured
            "$h:$min horas"
        },
        // «2020–2024», «10–15 grados» → «2020 a 2024». El guion corto solo entre años (un 2-1 es un resultado).
        Rule(Regex("""(?<=\d)\s?–\s?(?=\d)""")) { " a " },
        Rule(Regex("""(?<=$B\d{4})-(?=\d{4}$E)""")) { " a " },
        // Siglas de la prensa española.
        word("PP", "pepé"),
        word("PSOE", "pesoe"),
        word("CCOO", "Comisiones Obreras"),
        word("UE", spell("UE", "es")),
        word("IA", spell("IA", "es")),
        word("PNV", spell("PNV", "es")),
        word("ERC", spell("ERC", "es")),
        word("CGPJ", spell("CGPJ", "es")),
        word("COVID", "covid"),
        capsRule("es")
    ) + COMMON_RULES
}
