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

    /** Resultado de comprobar la traducción de un bloque: el texto que se enseña y los párrafos que se dejan en el original. */
    data class Checked(val text: String, val keptOriginal: Int)

    /**
     * Comprueba la traducción de un bloque con [problems] (P0: sin cifras, nombres ni etiquetas nuevas).
     * 1.12.5: antes, un solo fallo en un bloque de hasta 1.500 caracteres dejaba todo el bloque en el
     * original (una hora «9:00» por «9 Uhr» bastaba), y en muchos artículos solo se traducía el titular.
     * Ahora, si el bloque falla y la traducción tiene los mismos párrafos, se mira párrafo a párrafo y
     * solo se queda en el original el que falla.
     */
    fun check(source: String, translation: String, problems: (original: String, translated: String) -> Set<String>): Checked {
        if (translation.isNotBlank() && problems(source, translation).isEmpty()) return Checked(translation, 0)
        val sourceParagraphs = paragraphs(source)
        val translatedParagraphs = paragraphs(translation)
        if (sourceParagraphs.size < 2 || sourceParagraphs.size != translatedParagraphs.size) {
            return Checked(source, sourceParagraphs.size.coerceAtLeast(1))
        }
        var kept = 0
        val merged = sourceParagraphs.zip(translatedParagraphs).map { (original, translated) ->
            if (translated.isNotBlank() && problems(original, translated).isEmpty()) {
                translated
            } else {
                kept++
                original
            }
        }
        return Checked(merged.joinToString("\n\n"), kept)
    }

    private fun paragraphs(text: String): List<String> =
        text.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotBlank() }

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
