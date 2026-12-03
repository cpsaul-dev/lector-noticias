package dev.cpsaul.noticias.learning.engine

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Gramática en contexto: una pregunta corta sobre un punto de gramática de una frase de tus lecturas.
 * [focus] es el trozo literal de la frase sobre el que se pregunta («dem», «hat … beschlossen»).
 */
data class GrammarExercise(
    val sentence: String,
    val focus: String,
    val point: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

/** Una corrección de lo que escribiste: el trozo original, cómo queda y por qué, en una frase. */
data class WritingCorrection(
    val original: String,
    val corrected: String,
    val explanation: String
)

/** Corrección de tus 2 o 3 frases: el texto corregido, los cambios y algo concreto que hiciste bien. */
data class WritingFeedback(
    val corrected: String,
    val corrections: List<WritingCorrection>,
    val praise: String
)

object PracticeParsing {
    const val GRAMMAR_OPTION_COUNT = 4
    const val MAX_CORRECTIONS = 5

    /**
     * Valida la respuesta de la IA: el foco tiene que estar en la frase, 4 opciones distintas y
     * una correcta. Si algo no cuadra, null (la app lo trata como respuesta no válida).
     */
    fun parseGrammar(rawJson: String, sentence: String): GrammarExercise? {
        val obj = runCatching { JSONObject(extractJsonObject(rawJson)) }.getOrNull() ?: return null
        val focus = obj.optString("focus").trim()
        if (focus.isBlank() || !sentence.contains(focus)) return null
        val options = obj.optJSONArray("options").strings().map { it.trim() }.filter { it.isNotBlank() }
        if (options.size != GRAMMAR_OPTION_COUNT) return null
        if (options.map { it.lowercase(Locale.ROOT) }.toSet().size != options.size) return null
        val correct = obj.optInt("correctIndex", -1)
        if (correct !in options.indices) return null
        val question = obj.optString("question").trim()
        val explanation = obj.optString("explanation").trim()
        if (question.isBlank() || explanation.isBlank()) return null
        return GrammarExercise(
            sentence = sentence,
            focus = focus,
            point = obj.optString("point").trim(),
            question = question,
            options = options,
            correctIndex = correct,
            explanation = explanation
        )
    }

    fun parseWriting(rawJson: String): WritingFeedback? {
        val obj = runCatching { JSONObject(extractJsonObject(rawJson)) }.getOrNull() ?: return null
        val corrected = obj.optString("corrected").trim()
        if (corrected.isBlank()) return null
        val arr = obj.optJSONArray("corrections") ?: JSONArray()
        val corrections = (0 until arr.length()).mapNotNull { i ->
            val c = arr.optJSONObject(i) ?: return@mapNotNull null
            val original = c.optString("original").trim()
            val fixed = c.optString("corrected").trim()
            if (original.isBlank() || fixed.isBlank() || original == fixed) return@mapNotNull null
            WritingCorrection(original, fixed, c.optString("explanation").trim())
        }.take(MAX_CORRECTIONS)
        return WritingFeedback(
            corrected = corrected,
            corrections = corrections,
            praise = obj.optString("praise").trim()
        )
    }

    /** Qué palabras de la lista usaste de verdad en el texto corregido (por forma o lema, sin mayúsculas). */
    fun usedWords(text: String, words: List<Pair<String, String>>, locale: Locale): List<Int> {
        val tokens = UnicodeTextTokenizer.tokenizeWords(text, locale).map { it.text.lowercase(locale) }.toSet()
        return words.indices.filter { i ->
            val (surface, lemma) = words[i]
            surface.lowercase(locale) in tokens || lemma.lowercase(locale) in tokens ||
                // Verbos separables y formas flexionadas: basta con que aparezca la raíz del lema
                (lemma.length >= 5 && tokens.any { it.contains(lemma.lowercase(locale).dropLast(2)) })
        }
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }

    /** El primer objeto JSON del texto, aunque venga dentro de ```json … ```. */
    fun extractJsonObject(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }
}
