package dev.cpsaul.noticias.learning.engine

import org.json.JSONObject
import java.util.Locale

/** Una palabra que la IA propone aprender de un artículo, con la frase del texto donde aparece. */
data class PickedWord(val word: String, val sentence: String) {
    /** Posición de la palabra dentro de su frase (para buscarla como si la hubieras tocado). */
    val start: Int get() = sentence.indexOf(word)
    val end: Int get() = start + word.length
}

/**
 * «Añadir 5 palabras de este texto» (1.7.1): valida lo que propone la IA. Solo pasa una palabra si su
 * frase está literalmente en el texto y la palabra está dentro de esa frase; se quitan repetidas,
 * números y las que ya tienes (por tus propios datos: lemas y formas de tu vocabulario).
 */
object StudyWordPicks {
    const val ADD_COUNT = 5
    const val ASK_COUNT = 10
    private const val MAX_WORD_CHARS = 40

    fun parse(rawJson: String, sourceText: String, alreadyHave: Set<String>, max: Int = ADD_COUNT): List<PickedWord> {
        val json = runCatching {
            val start = rawJson.indexOf('{')
            val end = rawJson.lastIndexOf('}')
            JSONObject(rawJson.substring(start, end + 1))
        }.getOrNull() ?: return emptyList()
        val items = json.optJSONArray("words") ?: return emptyList()
        val text = normalize(sourceText)
        val have = alreadyHave.map { it.lowercase(Locale.ROOT) }.toSet()
        val seen = mutableSetOf<String>()
        val out = mutableListOf<PickedWord>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val word = item.optString("word").trim()
            val sentence = normalize(item.optString("sentence"))
            val key = word.lowercase(Locale.ROOT)
            when {
                word.isBlank() || word.length > MAX_WORD_CHARS -> continue
                word.any { it.isDigit() } -> continue
                sentence.isBlank() || !text.contains(sentence) -> continue
                !sentence.contains(word) -> continue
                key in have || !seen.add(key) -> continue
            }
            out += PickedWord(word, sentence)
            if (out.size >= max) break
        }
        return out
    }

    /** Espacios seguidos y saltos de línea cuentan como un espacio; quita las marcas de Markdown. */
    fun normalize(s: String): String =
        s.replace(Regex("[*_#>]+"), "").replace(Regex("\\s+"), " ").trim()
}
