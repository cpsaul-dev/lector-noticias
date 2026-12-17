package dev.cpsaul.noticias.domain.engine

import java.text.Normalizer

/**
 * «Buscar en el artículo» (1.19.0): encuentra un texto dentro del cuerpo que pinta el lector.
 *
 * Trabaja sobre los mismos trozos que dibuja `MarkdownArticleBody`: cada bloque (párrafo, título,
 * cita o lista) se parte en los textos que se ven (sin `**`, `*`, `` ` `` ni enlaces en Markdown),
 * así las posiciones de cada coincidencia sirven tal cual para resaltarla en pantalla.
 * No distingue mayúsculas ni tildes: «ministerio» encuentra «Ministério» y «MINISTERIO».
 */
object ReaderFind {

    /** Menos de dos letras darían cientos de coincidencias sin sentido. */
    const val MIN_QUERY = 2

    /** Una coincidencia: bloque del cuerpo, trozo visible dentro del bloque y posiciones en ese trozo. */
    data class Hit(val block: Int, val segment: Int, val start: Int, val end: Int)

    private val inline = Regex("""\*\*(.+?)\*\*|\*(.+?)\*|`([^`]+)`|\[([^\]]+)]\(([^)]+)\)""")
    private val orderedItem = Regex("""^\d+\.\s+""")

    /** El texto que se ve de una línea con Markdown en línea (negrita, cursiva, código y enlaces). */
    fun inlinePlain(text: String): String {
        val out = StringBuilder()
        var cursor = 0
        for (m in inline.findAll(text)) {
            if (m.range.first > cursor) out.append(text, cursor, m.range.first)
            out.append(m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + m.groupValues[4])
            cursor = m.range.last + 1
        }
        if (cursor < text.length) out.append(text, cursor, text.length)
        return out.toString()
    }

    /** Los textos que pinta el lector para un bloque, en orden; separadores y código no cuentan. */
    fun segments(block: String): List<String> = when {
        block == "---" || block == "***" -> emptyList()
        block.startsWith("```") && block.endsWith("```") && block.length >= 6 -> emptyList()
        block.startsWith("### ") -> listOf(inlinePlain(block.removePrefix("### ")))
        block.startsWith("## ") -> listOf(inlinePlain(block.removePrefix("## ")))
        block.startsWith("# ") -> listOf(inlinePlain(block.removePrefix("# ")))
        block.startsWith("> ") -> listOf(inlinePlain(block.removePrefix("> ")))
        block.startsWith("- ") -> block.lines().map { inlinePlain(it.trim().removePrefix("- ").trim()) }
        orderedItem.containsMatchIn(block) -> block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .map { inlinePlain(it.replaceFirst(orderedItem, "")) }
        else -> listOf(inlinePlain(block))
    }

    /** Una letra sin tilde y en minúscula; siempre una letra por letra, para no mover las posiciones. */
    fun fold(c: Char): Char {
        if (c.code < 128) return c.lowercaseChar()
        val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
        return base.lowercaseChar()
    }

    fun foldText(text: String): String {
        val chars = CharArray(text.length)
        for (i in text.indices) chars[i] = fold(text[i])
        return String(chars)
    }

    /** Dónde aparece [query] en [text] (sin solaparse). Vacío si la búsqueda es demasiado corta. */
    fun rangesIn(text: String, query: String): List<IntRange> {
        val q = foldText(query.trim())
        if (q.length < MIN_QUERY || text.length < q.length) return emptyList()
        val haystack = foldText(text)
        val out = mutableListOf<IntRange>()
        var from = 0
        while (true) {
            val at = haystack.indexOf(q, from)
            if (at < 0) break
            out += at until at + q.length
            from = at + q.length
        }
        return out
    }

    /** Todas las coincidencias del cuerpo, en el orden en que se leen. */
    fun hits(blocks: List<String>, query: String): List<Hit> {
        if (query.trim().length < MIN_QUERY) return emptyList()
        val out = mutableListOf<Hit>()
        blocks.forEachIndexed { b, block ->
            segments(block).forEachIndexed { s, text ->
                rangesIn(text, query).forEach { r -> out += Hit(b, s, r.first, r.last + 1) }
            }
        }
        return out
    }

    /** La siguiente (o anterior, con [step] = -1) coincidencia, dando la vuelta al llegar al final. */
    fun step(current: Int, total: Int, step: Int): Int =
        if (total <= 0) -1 else Math.floorMod(current + step, total)
}
