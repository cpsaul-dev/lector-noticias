package dev.cpsaul.noticias.learning.engine

/**
 * Utilidades para la lectura sincronizada: qué párrafo se muestra y qué parte
 * hay que resaltar mientras la voz lee el artículo.
 */
object ReadAlong {

    enum class ParagraphStyle { H1, H2, H3, QUOTE, BODY }

    /**
     * Texto visible de un párrafo Markdown (sin `#`, `>` ni `-` iniciales, ni marcas en línea como
     * `**negrita**` o enlaces) y su estilo. Es también lo que lee la voz, así no dice asteriscos ni URL.
     */
    fun displayForm(text: String): Pair<String, ParagraphStyle> {
        val trimmed = stripInlineMarkdown(text.trim())
        return when {
            trimmed.startsWith("### ") -> trimmed.removePrefix("### ").trim() to ParagraphStyle.H3
            trimmed.startsWith("## ") -> trimmed.removePrefix("## ").trim() to ParagraphStyle.H2
            trimmed.startsWith("# ") -> trimmed.removePrefix("# ").trim() to ParagraphStyle.H1
            trimmed.startsWith("> ") -> trimmed.removePrefix("> ").trim() to ParagraphStyle.QUOTE
            trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ").trim()}" to ParagraphStyle.BODY
            else -> trimmed to ParagraphStyle.BODY
        }
    }

    private val imageRegex = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val linkRegex = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val autoLinkRegex = Regex("""<(https?://[^>\s]+)>""")
    private val strongRegex = Regex("""(\*\*|__)(?=\S)(.+?)(?<=\S)\1""")
    private val emphasisRegex = Regex("""(?<![\w*])\*(?=\S)([^*\n]+?)(?<=\S)\*(?![\w*])|(?<![\w_])_(?=\S)([^_\n]+?)(?<=\S)_(?![\w_])""")
    private val codeRegex = Regex("""`([^`]+)`""")
    private val escapeRegex = Regex("""\\([\\`*_\[\](){}#>+\-.!])""")

    /** Quita las marcas Markdown en línea y deja solo el texto que se ve. */
    fun stripInlineMarkdown(text: String): String = text
        .replace(imageRegex, "")
        .replace(linkRegex, "$1")
        .replace(autoLinkRegex, "$1")
        .replace(strongRegex, "$2")
        .replace(emphasisRegex) { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
        .replace(codeRegex, "$1")
        .replace(escapeRegex, "$1")
        .trim()

    private val sentenceIdRegex = Regex("""^s_(\d+)_\d+$""")

    /** Párrafo de una frase del lector a partir de su id `s_<párrafo>_<frase>`; null si no tiene esa forma. */
    fun paragraphIndexOf(sentenceId: String?): Int? =
        sentenceId?.let { sentenceIdRegex.matchEntire(it) }?.groupValues?.get(1)?.toIntOrNull()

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
