package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.LexicalCoverageEstimate
import dev.cpsaul.noticias.learning.model.TextSpan
import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * Tokenizador Unicode basado en ICU (`BreakIterator`) con soporte de offsets exactos (round-trip),
 * compuestos alemanes, elisiones francesas, diacríticos, emoji, pares subrogados, RTL y CJK/tailandés.
 */
object UnicodeTextTokenizer {

    fun tokenizeWords(text: String, locale: Locale = Locale.ROOT): List<TextSpan> {
        if (text.isEmpty()) return emptyList()
        val iterator = BreakIterator.getWordInstance(locale)
        iterator.setText(text)
        val spans = mutableListOf<TextSpan>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val token = text.substring(start, end)
            if (isWordToken(token)) {
                spans += TextSpan(start = start, end = end, text = token)
            }
            start = end
            end = iterator.next()
        }
        return spans
    }

    fun wordAtOffset(text: String, offset: Int, locale: Locale = Locale.ROOT): TextSpan? {
        if (text.isEmpty() || offset < 0 || offset >= text.length) return null
        val iterator = BreakIterator.getWordInstance(locale)
        iterator.setText(text)
        val end = iterator.following(offset)
        if (end == BreakIterator.DONE) return null
        val start = iterator.previous()
        if (start == BreakIterator.DONE || start >= end) return null
        val candidate = text.substring(start, end)
        return if (isWordToken(candidate)) TextSpan(start, end, candidate) else null
    }

    fun splitSentences(text: String, locale: Locale = Locale.ROOT): List<TextSpan> {
        if (text.isBlank()) return emptyList()
        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(text)
        val spans = mutableListOf<TextSpan>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            var s = start
            var e = end
            while (s < e && text[s].isWhitespace()) s++
            while (e > s && text[e - 1].isWhitespace()) e--
            if (s < e) {
                spans += TextSpan(s, e, text.substring(s, e))
            }
            start = end
            end = iterator.next()
        }
        return spans
    }

    fun sentenceAtOffset(text: String, offset: Int, locale: Locale = Locale.ROOT): TextSpan? {
        if (text.isBlank() || offset < 0 || offset >= text.length) return null
        return splitSentences(text, locale).firstOrNull { offset in it.start until it.end }
            ?: splitSentences(text, locale).minByOrNull { span ->
                when {
                    offset < span.start -> span.start - offset
                    offset >= span.end -> offset - span.end + 1
                    else -> 0
                }
            }
    }

    private fun isWordToken(token: String): Boolean {
        if (token.isBlank()) return false
        var i = 0
        while (i < token.length) {
            val cp = token.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun normalizeForLookup(word: String): String =
        Normalizer.normalize(word.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")

    fun localeForLanguage(langCode: String): Locale = when (langCode.lowercase(Locale.ROOT)) {
        "de" -> Locale.GERMAN
        "en" -> Locale.ENGLISH
        "fr" -> Locale.FRENCH
        "es" -> Locale("es")
        else -> Locale.ROOT
    }

    private val esMarkers = setOf("el", "la", "los", "las", "de", "que", "en", "una", "por", "para", "con", "del")
    private val deMarkers = setOf("der", "die", "das", "und", "ist", "nicht", "mit", "auf", "für", "ein", "eine", "von")
    private val enMarkers = setOf("the", "and", "of", "to", "in", "is", "that", "for", "with", "on", "are", "from")
    private val frMarkers = setOf("le", "la", "les", "des", "et", "est", "dans", "pour", "une", "que", "qui", "avec")

    fun detectLanguage(text: String): String {
        val tokens = tokenizeWords(text.take(2_500)).map { it.text.lowercase(Locale.ROOT) }
        if (tokens.size < 4) return "unknown"
        val scores = mapOf(
            "es" to tokens.count { it in esMarkers },
            "de" to tokens.count { it in deMarkers } + (if (text.contains('ß') || text.contains('ü') || text.contains('ä') || text.contains('ö')) 2 else 0),
            "en" to tokens.count { it in enMarkers },
            "fr" to tokens.count { it in frMarkers }
        )
        val best = scores.maxByOrNull { it.value } ?: return "unknown"
        return if (best.value >= 2) best.key else "unknown"
    }

    fun estimateLexicalCoverage(
        text: String,
        targetLang: String,
        frequentWords: Set<String>,
        knownLemmas: Set<String>,
        resolvedSurfaceToLemma: Map<String, String> = emptyMap()
    ): LexicalCoverageEstimate {
        val locale = localeForLanguage(targetLang)
        val words = tokenizeWords(text, locale)
        if (words.isEmpty()) {
            return LexicalCoverageEstimate(0, 0, 0, 0, 0)
        }
        var knownCount = 0
        var lemmatisedCount = 0
        for (span in words) {
            val lower = span.text.lowercase(locale)
            val lemma = resolvedSurfaceToLemma[lower]
            if (lemma != null) lemmatisedCount++
            val checkKey = lemma ?: lower
            if (checkKey in knownLemmas || lower in frequentWords || normalizeForLookup(checkKey) in frequentWords) {
                knownCount++
            }
        }
        val exactPct = ((knownCount * 100.0) / words.size).toInt().coerceIn(0, 100)
        // Sin lematización completa, mostrar intervalo de incertidumbre (+/- 4 %)
        val uncertainty = if (lemmatisedCount >= words.size / 2) 1 else 4
        return LexicalCoverageEstimate(
            totalRunningWords = words.size,
            knownOrFrequentCount = knownCount,
            coveragePercentLow = (exactPct - uncertainty).coerceIn(0, 100),
            coveragePercentHigh = (exactPct + uncertainty).coerceIn(0, 100),
            lemmatisedCount = lemmatisedCount
        )
    }
}
