package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import java.text.Normalizer

/**
 * Búsqueda de artículos sin distinguir mayúsculas ni tildes.
 *
 * El índice FTS4 de Room usa el tokenizador «simple», que solo pasa a minúsculas las letras ASCII:
 * «österreich» no encontraba «Österreich», ni «energia» «energía». Por eso el titular y el resumen
 * se comparan aquí, plegados, además de lo que devuelva el índice para el cuerpo.
 */
object ArticleSearch {
    private val combiningMarks = Regex("""\p{Mn}+""")
    private val wordToken = Regex("""[\p{L}\p{N}]+""")

    /** Consulta MATCH del índice FTS: cada palabra como prefijo («klima*»); null si no hay palabras. */
    fun ftsQuery(query: String): String? =
        wordToken.findAll(query.trim()).map { "${it.value}*" }.toList()
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" ")

    /** Minúsculas y sin tildes ni diéresis («Österreich» → «osterreich»; la ß queda como «ss»). */
    fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .replace("ß", "ss")

    /**
     * true si el artículo encaja con la búsqueda. [ftsMatchedIds] es lo que encontró el índice
     * (null si aún no ha respondido): entonces el cuerpo también se compara aquí.
     */
    fun matches(article: ArticleEntity, query: String, ftsMatchedIds: Set<String>?): Boolean {
        val q = fold(query.trim())
        if (q.isBlank()) return true
        if (ftsMatchedIds != null && article.id in ftsMatchedIds) return true
        if (fold(article.title).contains(q)) return true
        if (article.summary?.let { fold(it).contains(q) } == true) return true
        // El cuerpo es largo: mientras el índice no responde, basta con minúsculas, como antes.
        return ftsMatchedIds == null && article.contentMarkdown.lowercase().contains(query.trim().lowercase())
    }
}
