package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import java.text.Normalizer

/** Comprueba que una cita está, palabra por palabra, en el titular o el texto de un artículo. */
object QuoteMatcher {

    const val MIN_QUOTE_WORDS = 5

    fun appearsIn(quote: String, article: ArticleEntity): Boolean =
        appearsIn(quote, "${article.title}\n${article.contentMarkdown}")

    fun appearsIn(quote: String, text: String): Boolean {
        val q = normalize(quote)
        if (q.split(' ').count { it.isNotBlank() } < MIN_QUOTE_WORDS) return false
        return normalize(InjectionFilter.clean(text)).contains(q)
    }

    /**
     * El párrafo del texto donde está [quote] (párrafos separados por una línea en blanco), o null.
     * Sirve para comprobar algo contra la parte exacta del artículo y no contra todo (1.8.1).
     */
    fun paragraphOf(quote: String, text: String): String? {
        val q = normalize(quote)
        if (q.isBlank()) return null
        return InjectionFilter.clean(text).split(Regex("""\n\s*\n""")).firstOrNull { normalize(it).contains(q) }
    }

    /** Minúsculas, sin marcas de Markdown, comillas ni guiones distintos, y espacios simples. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .replace("­", "")
            .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            .lowercase()
            .replace(Regex("""[«»“”„‟"'‘’‚‛*_`#>]"""), "")
            .replace(Regex("""[‐‑‒–—―]"""), "-")
            .replace("…", "...")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', ',', ';', ':')
}
