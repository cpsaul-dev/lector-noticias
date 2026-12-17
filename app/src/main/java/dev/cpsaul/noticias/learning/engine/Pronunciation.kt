package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Pronunciación (karaoke fase 3, 1.18.0): compara la frase que dijiste, tal como la entendió el
 * reconocimiento de voz del propio móvil, con la frase del texto. Cada palabra sale «entendida» (verde)
 * o «no entendida» (ámbar). No puntúa el acento: solo dice si el móvil entendió cada palabra.
 * El audio nunca sale del móvil y no se guarda.
 */
object PronunciationCheck {
    data class WordResult(val range: IntRange, val understood: Boolean)

    data class Result(val words: List<WordResult>) {
        val understoodCount: Int get() = words.count { it.understood }
        val total: Int get() = words.size
        val allUnderstood: Boolean get() = words.isNotEmpty() && words.all { it.understood }
    }

    /**
     * Las palabras de [expected] (posiciones en ella) marcadas según aparezcan, en orden, en alguna de
     * las transcripciones [heard] (el reconocedor da varias; vale la que más acierta). Las cifras
     * cuentan como entendidas: el reconocedor las escribe con letras o con números.
     */
    fun compare(expected: String, heard: List<String>, locale: Locale): Result {
        val words = UnicodeTextTokenizer.tokenizeWords(expected, locale).filter { w -> w.text.any { it.isLetterOrDigit() } }
        if (words.isEmpty()) return Result(emptyList())
        val keys = words.map { normalize(it.text, locale) }
        val best = heard.ifEmpty { listOf("") }.map { h ->
            val got = UnicodeTextTokenizer.tokenizeWords(h, locale).map { normalize(it.text, locale) }.filter { it.isNotEmpty() }
            matched(keys, got)
        }.maxByOrNull { m -> m.count { it } } ?: BooleanArray(keys.size)
        return Result(
            words.mapIndexed { i, w ->
                WordResult(w.start until w.end, best[i] || w.text.any(Char::isDigit))
            }
        )
    }

    /** Qué palabras esperadas aparecen en lo oído, en el mismo orden (subsecuencia común más larga). */
    private fun matched(expected: List<String>, got: List<String>): BooleanArray {
        val n = expected.size
        val m = got.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (same(expected[i], got[j])) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val out = BooleanArray(n)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                same(expected[i], got[j]) -> { out[i] = true; i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> i++
                else -> j++
            }
        }
        return out
    }

    /** Igual, o casi igual en palabras largas (una letra de diferencia: «Pensionserhöhung»/«pensionserhöhungen» no). */
    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 6 || kotlin.math.abs(a.length - b.length) > 1) return false
        return editDistanceAtMostOne(a, b)
    }

    private fun editDistanceAtMostOne(a: String, b: String): Boolean {
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++; continue }
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                a.length < b.length -> j++
                else -> { i++; j++ }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    /** Minúsculas, «ß» como «ss» y sin signos. */
    fun normalize(word: String, locale: Locale): String =
        word.lowercase(locale).replace("ß", "ss").filter { it.isLetterOrDigit() }
}

/** Frases para practicar la pronunciación: de tus lecturas, ni muy cortas ni muy largas, sin repetir. */
object PronunciationSentences {
    const val MIN_WORDS = 4
    const val MAX_WORDS = 16
    const val ROUND_SIZE = 5

    fun pick(sentences: List<String>, locale: Locale, max: Int = ROUND_SIZE): List<String> {
        val seen = mutableSetOf<String>()
        return sentences
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { s -> UnicodeTextTokenizer.tokenizeWords(s, locale).count { w -> w.text.any(Char::isLetter) } in MIN_WORDS..MAX_WORDS }
            .filter { seen.add(it.lowercase(locale)) }
            .take(max)
    }
}
