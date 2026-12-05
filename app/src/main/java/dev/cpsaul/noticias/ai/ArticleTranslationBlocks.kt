package dev.cpsaul.noticias.ai

/**
 * Parte el cuerpo Markdown de un artículo en bloques para traducirlo entero y ponerlo en el lector
 * en lugar del original. Corta siempre entre párrafos; las imágenes (`![…](…)`) no se traducen.
 */
object ArticleTranslationBlocks {

    const val DEFAULT_MAX_CHARS = 1_500

    data class Block(val text: String, val translatable: Boolean)

    fun split(markdown: String, maxChars: Int = DEFAULT_MAX_CHARS): List<Block> {
        val paragraphs = markdown
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val blocks = mutableListOf<Block>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                blocks += Block(current.toString(), translatable = true)
                current.clear()
            }
        }
        for (p in paragraphs) {
            if (p.startsWith("![")) {
                flush()
                blocks += Block(p, translatable = false)
                continue
            }
            if (current.isNotEmpty() && current.length + p.length + 2 > maxChars) flush()
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(p)
            if (current.length >= maxChars) flush()
        }
        flush()
        return blocks
    }

    /** Une los bloques: los ya traducidos y, detrás, los que faltan en el idioma original. */
    fun join(blocks: List<Block>, translated: Map<Int, String>): String =
        blocks.mapIndexed { index, block -> translated[index] ?: block.text }.joinToString("\n\n")

    /** Quita lo que algunos modelos añaden alrededor de la traducción (delimitadores o vallas de código). */
    fun clean(output: String): String = output
        .replace(Regex("""<<<(DATO|FIN)-[A-Za-z0-9]+>>>"""), "")
        .trim()
        .removePrefix("```markdown")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()

    /** Titular traducido en una sola línea, sin «#» ni comillas que añaden algunos modelos. */
    fun cleanTitle(output: String): String = clean(output)
        .lineSequence()
        .map { it.trim().trimStart('#').trim() }
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
        .removeSurrounding("\"")
        .removeSurrounding("«", "»")
        .trim()
}
