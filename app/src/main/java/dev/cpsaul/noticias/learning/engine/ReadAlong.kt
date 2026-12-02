package dev.cpsaul.noticias.learning.engine

/**
 * Utilidades para la lectura sincronizada: qué párrafo se muestra y qué parte
 * hay que resaltar mientras la voz lee el artículo.
 */
object ReadAlong {

    enum class ParagraphStyle { H1, H2, H3, QUOTE, BODY }

    /** Texto visible de un párrafo Markdown (sin `#`, `>` ni `-` iniciales) y su estilo. */
    fun displayForm(text: String): Pair<String, ParagraphStyle> {
        val trimmed = text.trim()
        return when {
            trimmed.startsWith("### ") -> trimmed.removePrefix("### ").trim() to ParagraphStyle.H3
            trimmed.startsWith("## ") -> trimmed.removePrefix("## ").trim() to ParagraphStyle.H2
            trimmed.startsWith("# ") -> trimmed.removePrefix("# ").trim() to ParagraphStyle.H1
            trimmed.startsWith("> ") -> trimmed.removePrefix("> ").trim() to ParagraphStyle.QUOTE
            trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ").trim()}" to ParagraphStyle.BODY
            else -> text to ParagraphStyle.BODY
        }
    }

    /** Partes a resaltar dentro de un párrafo: la frase que suena y, si se sabe, la palabra. */
    data class Highlight(val sentence: IntRange, val word: IntRange?)

    /**
     * Busca la frase que se está leyendo dentro del texto visible del párrafo.
     * [wordStart] y [wordEnd] son posiciones dentro de la frase (de `onRangeStart`); -1 si no hay.
     * Devuelve null si la frase no está en este párrafo.
     */
    fun locate(paragraphText: String, activeSentence: String, wordStart: Int, wordEnd: Int): Highlight? {
        val sentence = activeSentence.trim()
        if (sentence.isEmpty()) return null
        val idx = paragraphText.indexOf(sentence)
        if (idx < 0) return null
        val lead = activeSentence.indexOf(sentence)
        val ws = wordStart - lead
        val we = wordEnd - lead
        val word = if (ws >= 0 && we > ws && we <= sentence.length) (idx + ws) until (idx + we) else null
        return Highlight(sentence = idx until idx + sentence.length, word = word)
    }
}
