package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/** Modos de karaoke de la lectura en voz alta en el modo aprender (fase 1: sin micrófono ni IA). */
enum class KaraokeMode {
    /** Lectura normal, frase tras frase. */
    OFF,

    /** La frase que suena se repite sin parar; tocar otra frase la pone en bucle. */
    LOOP,

    /** Escucha y repite: tras cada frase, un silencio para leerla en voz alta, y sigue sola. */
    LISTEN_REPEAT,

    /** La voz suena a volumen cero: el resaltado avanza a su ritmo y tú lees en voz alta. */
    SILENT_NARRATOR,

    /** Huecos al escuchar: una palabra por frase se oculta y se elige entre tres sin parar el audio. */
    CLOZE,

    /**
     * Repite por bloques (fase 2, 1.17.0): la frase suena en bloques de sentido («Die Regierung hat
     * am Dienstag» · «angekündigt, …»), con tu turno tras cada uno, y al final la frase entera.
     */
    CHUNKS
}

/** Tiempos y búsquedas del karaoke, sin Android, para poder probarlos. */
object KaraokeTiming {
    const val MIN_REPEAT_PAUSE_MS = 4_000L
    const val MAX_REPEAT_PAUSE_MS = 12_000L
    private const val MS_PER_WORD_AT_1X = 420L

    /** Repetir una frase de prensa cuesta más que oírla: el silencio es un 30 % más largo que la frase. */
    const val REPEAT_PAUSE_FACTOR = 1.3

    /** Respiro entre frases en la lectura normal, para procesar la que acaba de sonar. */
    const val SENTENCE_PAUSE_MS = SpeechText.SENTENCE_PAUSE_MS

    /**
     * Silencio de «Escucha y repite»: lo que tardó la voz en decir la frase (o una estimación por
     * palabras y velocidad) por [REPEAT_PAUSE_FACTOR], y nunca menos de 4 s ni más de 12 s.
     */
    fun repeatPauseMillis(spokenMillis: Long?, sentence: String, rate: Float): Long {
        val estimate = spokenMillis?.takeIf { it > 0 } ?: run {
            val words = sentence.trim().split(Regex("\\s+")).count { it.isNotBlank() }
            (words * MS_PER_WORD_AT_1X / rate.coerceAtLeast(0.1f)).toLong()
        }
        return (estimate * REPEAT_PAUSE_FACTOR).toLong().coerceIn(MIN_REPEAT_PAUSE_MS, MAX_REPEAT_PAUSE_MS)
    }

    /**
     * Posición en la lista de reproducción de la frase que se tocó. Compara sin espacios de más;
     * si no coincide exacta, la que contiene a la otra. null si no está.
     */
    fun indexOfSentence(playlist: List<String>, tapped: String): Int? {
        val target = normalize(tapped)
        if (target.isEmpty()) return null
        val normalized = playlist.map(::normalize)
        normalized.indexOfFirst { it == target }.takeIf { it >= 0 }?.let { return it }
        return normalized.indexOfFirst { it.isNotEmpty() && (it.contains(target) || target.contains(it)) }
            .takeIf { it >= 0 }
    }

    private fun normalize(s: String): String = s.trim().replace(Regex("\\s+"), " ")
}

/**
 * Huecos al escuchar: qué palabra se oculta en cada frase y entre qué opciones se elige.
 * Las opciones salen del propio artículo, nunca de la IA.
 */
object KaraokeCloze {
    private const val MIN_FALLBACK_LENGTH = 6
    const val OPTIONS = 3

    /**
     * La palabra que se oculta en [sentence] (posiciones dentro de ella): primero una de las que
     * estás aprendiendo ([markedForms], en minúscula); si no hay, la más larga de al menos 6 letras.
     * null si la frase no tiene ninguna adecuada.
     */
    fun target(sentence: String, markedForms: Set<String>, locale: Locale): IntRange? {
        val words = UnicodeTextTokenizer.tokenizeWords(sentence, locale).filter { span -> span.text.any { it.isLetter() } }
        if (words.size < 3) return null
        val marked = words.firstOrNull { it.text.lowercase(locale) in markedForms }
        val chosen = marked ?: words.drop(1)
            .filter { it.text.length >= MIN_FALLBACK_LENGTH }
            .maxByOrNull { it.text.length }
            ?: return null
        return chosen.start until chosen.end
    }

    /**
     * Palabras ocultas de un párrafo: una por frase, en posiciones del párrafo. Las frases cuya
     * [key] esté en [revealed] (ya respondidas o ya pasadas) quedan enteras.
     */
    fun hiddenSpans(
        paragraph: String,
        markedForms: Set<String>,
        locale: Locale,
        revealed: Set<String> = emptySet()
    ): List<IntRange> =
        UnicodeTextTokenizer.splitSentences(paragraph, locale)
            .filter { key(it.text) !in revealed }
            .mapNotNull { s -> target(s.text, markedForms, locale)?.let { r -> (s.start + r.first)..(s.start + r.last) } }

    /** Clave de una frase para recordar si ya se respondió: sin espacios de más. */
    fun key(sentence: String): String = sentence.trim().replace(Regex("\\s+"), " ")

    /**
     * Tres opciones para [answer]: ella y dos palabras distintas del artículo que suenan parecido o tienen largo parecido,
     * en un orden fijo para la misma frase (no cambian al recomponer la pantalla).
     */
    fun options(answer: String, articleText: String, locale: Locale): List<String> {
        val lowerAnswer = answer.lowercase(locale)
        val seen = mutableSetOf(lowerAnswer)
        val pool = UnicodeTextTokenizer.tokenizeWords(articleText, locale)
            .map { it.text }
            .filter { w -> w.all { it.isLetter() || it == '-' } && w.length >= 3 }
            .filter { seen.add(it.lowercase(locale)) }
        val sameCase = pool.filter { it.first().isUpperCase() == answer.first().isUpperCase() }
        // En alemán, primero las que suenan más parecido; después, largo parecido
        val german = locale.language == "de"
        val byCloseness = (sameCase.ifEmpty { pool })
            .sortedWith(
                compareBy<String> { if (german && PhoneticKey.soundsAlike(it, answer)) 0 else 1 }
                    .thenBy { kotlin.math.abs(it.length - answer.length) }
                    .thenBy { it.lowercase(locale) }
            )
        val distractors = byCloseness.take(OPTIONS - 1)
        val all = (distractors + answer)
        // Orden estable pero no siempre con la respuesta al final.
        val shift = Math.floorMod(answer.hashCode(), all.size)
        return all.indices.map { all[(it + shift) % all.size] }
    }
}

/**
 * Bloques de sentido de una frase para «Repite por bloques» (fase 2 del karaoke), sin IA: se corta
 * en la puntuación interior (coma, punto y coma, dos puntos, rayas) y, si un trozo sigue largo, antes
 * de una conjunción o subordinante, o antes de una preposición. Cada bloque tiene de 2 a 7 palabras
 * más o menos; las palabras sueltas se unen al bloque de al lado.
 */
object SenseChunker {
    const val MAX_WORDS = 7
    private const val MIN_WORDS = 2

    private val GERMAN_BREAK_BEFORE = setOf(
        "und", "aber", "oder", "denn", "sondern", "doch", "dass", "weil", "obwohl", "wenn", "als", "ob",
        "damit", "sodass", "nachdem", "während", "bevor", "wobei", "indem", "seit", "falls", "sofern",
        "welche", "welcher", "welches", "um"
    )
    private val GERMAN_PREPOSITIONS = setOf(
        "an", "auf", "aus", "bei", "durch", "für", "gegen", "hinter", "in", "im", "ins", "am", "mit", "nach",
        "neben", "ohne", "über", "unter", "vor", "vom", "von", "zu", "zum", "zur", "zwischen", "wegen", "trotz", "laut"
    )
    private val GENERIC_BREAK_BEFORE = setOf(
        "and", "but", "or", "because", "that", "which", "who", "when", "while", "y", "pero", "o", "que",
        "porque", "cuando", "mientras", "et", "mais", "ou", "parce", "quand", "qui"
    )

    /** Bloques como posiciones dentro de [sentence]; una sola frase corta devuelve un único bloque. */
    fun chunks(sentence: String, locale: Locale): List<IntRange> {
        val words = UnicodeTextTokenizer.tokenizeWords(sentence, locale).filter { w -> w.text.any { it.isLetterOrDigit() } }
        if (words.isEmpty()) return emptyList()
        if (words.size <= MAX_WORDS) return listOf(0 until trimmedEnd(sentence))
        val german = locale.language == "de"
        val breakBefore = if (german) GERMAN_BREAK_BEFORE else GENERIC_BREAK_BEFORE
        val preps = if (german) GERMAN_PREPOSITIONS else emptySet()

        // 1) Cortes por puntuación interior: un bloque acaba en la palabra que lleva la coma detrás.
        val groups = mutableListOf<MutableList<Int>>(mutableListOf())
        words.forEachIndexed { i, w ->
            groups.last().add(i)
            val next = words.getOrNull(i + 1) ?: return@forEachIndexed
            val between = sentence.substring(w.end, next.start)
            if (between.any { it == ',' || it == ';' || it == ':' || it == '–' || it == '—' || it == '(' || it == ')' }) {
                groups.add(mutableListOf())
            }
        }
        // 2) Trozos largos: antes de conjunción/subordinante y, si aún sobra, antes de preposición.
        val refined = groups.filter { it.isNotEmpty() }.flatMap { g -> splitLong(g, words.map { it.text.lowercase(locale) }, breakBefore, preps) }
        // 3) Palabras sueltas al bloque de al lado.
        val merged = mutableListOf<List<Int>>()
        refined.forEach { g ->
            if (merged.isNotEmpty() && (g.size < MIN_WORDS || merged.last().size < MIN_WORDS) && merged.last().size + g.size <= MAX_WORDS + 1) {
                merged[merged.lastIndex] = merged.last() + g
            } else {
                merged.add(g)
            }
        }
        return merged.mapIndexed { idx, g ->
            val start = if (idx == 0) 0 else words[g.first()].start
            val end = if (idx == merged.lastIndex) trimmedEnd(sentence) else words[merged[idx + 1].first()].start
            start until trimEnd(sentence, start, end)
        }
    }

    private fun splitLong(group: List<Int>, lower: List<String>, breakBefore: Set<String>, preps: Set<String>): List<List<Int>> {
        if (group.size <= MAX_WORDS) return listOf(group)
        fun cutAt(candidates: Set<String>): Int? {
            // El corte más cercano al centro, sin dejar bloques de menos de 2 palabras
            val mid = group.size / 2
            return (MIN_WORDS until group.size - MIN_WORDS + 1)
                .filter { lower[group[it]] in candidates }
                .minByOrNull { kotlin.math.abs(it - mid) }
        }
        val cut = cutAt(breakBefore) ?: cutAt(preps) ?: (group.size / 2)
        return splitLong(group.subList(0, cut), lower, breakBefore, preps) +
            splitLong(group.subList(cut, group.size), lower, breakBefore, preps)
    }

    private fun trimmedEnd(s: String): Int = s.trimEnd().length

    private fun trimEnd(s: String, start: Int, end: Int): Int {
        var e = end
        while (e > start && s[e - 1].isWhitespace()) e--
        return e
    }
}
