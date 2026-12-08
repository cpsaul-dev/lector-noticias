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

    /** Largo máximo de una opción de gramática: cabe en una línea del botón a 360 dp. */
    const val MAX_GRAMMAR_OPTION_CHARS = 32

    /**
     * Dónde resaltar el foco en la frase: solo si aparece una vez. Si «die» sale dos veces, no se
     * resalta ninguna, porque marcar la que no es confundiría más que no marcar.
     */
    fun uniqueFocusRange(sentence: String, focus: String?): IntRange? {
        if (focus.isNullOrBlank()) return null
        val start = sentence.indexOf(focus)
        if (start < 0 || sentence.indexOf(focus, start + 1) >= 0) return null
        return start until start + focus.length
    }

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
        // Si la frase ya contiene otra opción tal cual como foco, habría dos respuestas defendibles
        if (options.withIndex().any { (i, o) -> i != correct && o.equals(focus, ignoreCase = true) }) return null
        val point = obj.optString("point").trim()
        // Preguntas de caso: las 4 opciones las pone la app (siempre los 4 casos, en el mismo orden),
        // así la IA no puede dejar dos casos válidos ni inventar uno
        val caseAnswer = caseOf(options[correct])
        val closed = if (caseAnswer != null && (isCaseQuestion(point) || options.count { caseOf(it) != null } >= 3)) {
            CASES to CASES.indexOf(caseAnswer)
        } else {
            options to correct
        }
        // Una opción que no cabe en una línea del botón escondería justo la diferencia entre dos respuestas
        if (closed.first.any { it.length > MAX_GRAMMAR_OPTION_CHARS }) return null
        return GrammarExercise(
            sentence = sentence,
            focus = focus,
            point = point,
            question = question,
            options = closed.first,
            correctIndex = closed.second,
            explanation = explanation
        )
    }

    /** Los cuatro casos del alemán, en el orden de las gramáticas. */
    val CASES = listOf("Nominativ", "Akkusativ", "Dativ", "Genitiv")

    private fun isCaseQuestion(point: String): Boolean {
        val p = point.lowercase(Locale.ROOT)
        return listOf("kasus", "case", "caso", "dativ", "akkusativ", "genitiv", "nominativ").any { p.contains(it) }
    }

    /** «Dativ», «dativo», «dative», «Dat.», «Akk.» → el caso; cualquier otra cosa → null. */
    internal fun caseOf(option: String): String? {
        val o = option.trim().lowercase(Locale.ROOT).removeSuffix(".")
        return when (o) {
            "nom", "nominativ", "nominative", "nominativo" -> "Nominativ"
            "akk", "acc", "akkusativ", "accusative", "acusativo" -> "Akkusativ"
            "dat", "dativ", "dative", "dativo" -> "Dativ"
            "gen", "genitiv", "genitive", "genitivo" -> "Genitiv"
            else -> null
        }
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

    /**
     * Qué palabras de la lista usaste de verdad en tu texto (por forma o lema, sin mayúsculas).
     * Formas flexionadas: un sustantivo o adjetivo cuenta si una palabra empieza por el lema
     * («Gesetzes»); un verbo, si aparece su raíz sin la terminación del infinitivo («beschloss»,
     * «kündigte … an»). Así «Gesetz» ya no cuenta por «Gesellschaft».
     */
    fun usedWords(text: String, words: List<Pair<String, String>>, locale: Locale): List<Int> {
        val tokens = UnicodeTextTokenizer.tokenizeWords(text, locale).map { it.text.lowercase(locale) }.toSet()
        return words.indices.filter { i ->
            val (surface, lemmaRaw) = words[i]
            val lemma = lemmaRaw.removePrefix("sich ").trim().lowercase(locale)
            val form = surface.lowercase(locale)
            if (form in tokens || lemma in tokens) return@filter true
            val verbStem = verbStem(lemmaRaw.removePrefix("sich ").trim(), locale)
            when {
                verbStem != null -> tokens.any { it.contains(verbStem) }
                lemma.length >= 4 -> tokens.any { it.startsWith(lemma) }
                else -> false
            }
        }
    }

    /** Raíz de un infinitivo alemán en minúscula («beschließen» → «beschließ»); null si no parece un verbo. */
    private fun verbStem(lemma: String, locale: Locale): String? {
        if (lemma.isBlank() || lemma.first().isUpperCase()) return null
        val l = lemma.lowercase(locale)
        val stem = when {
            l.endsWith("ern") || l.endsWith("eln") -> l.dropLast(1)
            l.endsWith("en") -> l.dropLast(2)
            else -> return null
        }
        return stem.takeIf { it.length >= 4 }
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
