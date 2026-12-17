package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.CefrLevel
import java.util.Locale

/**
 * Nivel aproximado de un artículo (A2–C1), sin IA y en el móvil (1.16.0). Mide lo que hace difícil
 * leer prensa: frases largas, palabras largas (en alemán, compuestos), subordinadas y, en alemán, el
 * estilo indirecto en Konjunktiv I («sei», «habe»). Es una orientación, no una prueba: la etiqueta
 * dice «aprox.» y nunca baja de A2 ni pasa de C1.
 */
object ArticleLevelEstimator {
    private const val MIN_WORDS = 60
    private const val MIN_SENTENCES = 3
    private const val LONG_WORD_LETTERS = 12

    private val GERMAN_SUBORDINATORS = setOf(
        "dass", "weil", "obwohl", "wenn", "als", "ob", "damit", "sodass", "nachdem", "während",
        "bevor", "wobei", "indem", "seit", "seitdem", "falls", "sofern", "welche", "welcher", "welches",
        "deren", "dessen", "wodurch", "worauf", "weshalb", "wogegen"
    )
    private val GERMAN_KONJUNKTIV_I = setOf(
        "sei", "seien", "habe", "werde", "könne", "müsse", "solle", "wolle", "dürfe", "gebe"
    )

    /** Las medidas que pesan en el nivel (para probarlas y explicarlas). */
    data class Metrics(
        val wordsPerSentence: Double,
        val longWordRatio: Double,
        val subordinatesPerSentence: Double,
        val konjunktivPerSentence: Double
    ) {
        val score: Double
            get() = (wordsPerSentence - 8.0) / 4.0 +
                longWordRatio * 20.0 +
                subordinatesPerSentence +
                konjunktivPerSentence * 1.5
    }

    fun metrics(text: String, locale: Locale): Metrics? {
        val clean = StudyWordPicks.normalize(text)
        val sentences = UnicodeTextTokenizer.splitSentences(clean, locale)
            .map { it.text }
            .filter { s -> UnicodeTextTokenizer.tokenizeWords(s, locale).size >= 2 }
        val words = sentences.flatMap { s ->
            UnicodeTextTokenizer.tokenizeWords(s, locale).map { it.text }.filter { w -> w.any(Char::isLetter) }
        }
        if (sentences.size < MIN_SENTENCES || words.size < MIN_WORDS) return null
        val german = locale.language == "de"
        val lower = words.map { it.lowercase(locale) }
        val n = sentences.size.toDouble()
        return Metrics(
            wordsPerSentence = words.size / n,
            longWordRatio = words.count { w -> w.count(Char::isLetter) >= LONG_WORD_LETTERS }.toDouble() / words.size,
            subordinatesPerSentence = if (german) lower.count { it in GERMAN_SUBORDINATORS } / n else 0.0,
            konjunktivPerSentence = if (german) lower.count { it in GERMAN_KONJUNKTIV_I } / n else 0.0
        )
    }

    /** null si el texto es demasiado corto para decir algo. */
    fun estimate(text: String, locale: Locale): CefrLevel? {
        val score = metrics(text, locale)?.score ?: return null
        return when {
            score < 1.5 -> CefrLevel.A2
            score < 3.2 -> CefrLevel.B1
            score < 5.0 -> CefrLevel.B2
            else -> CefrLevel.C1
        }
    }
}

/**
 * Glosario personal (1.16.0): al tocar una palabra que ya está en tu vocabulario, la ficha sale al
 * momento de tus datos, sin IA. Solo si no hay duda del sentido: la frase es una de las tuyas, o la
 * palabra tiene un solo sentido guardado. Si no, se pregunta a la IA como siempre.
 */
object PersonalGlossary {
    data class Entry(
        val id: String,
        val lemma: String,
        val surfaceForm: String,
        val declaredKnown: Boolean,
        val contexts: List<String>
    )

    fun match(tapped: String, sentence: String, entries: List<Entry>, locale: Locale): Entry? {
        val form = tapped.trim().lowercase(locale)
        if (form.isBlank()) return null
        val candidates = entries.filter {
            it.surfaceForm.trim().lowercase(locale) == form || it.lemma.trim().lowercase(locale) == form
        }
        if (candidates.isEmpty()) return null
        val key = normalize(sentence)
        candidates.firstOrNull { e -> e.contexts.any { normalize(it) == key } }?.let { return it }
        return candidates.singleOrNull()
    }

    private fun normalize(s: String): String = s.trim().replace(Regex("\\s+"), " ")
}
