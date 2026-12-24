package dev.cpsaul.noticias.ui.screens

import dev.cpsaul.noticias.ai.ArticleNotesBuilder
import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * El texto del artículo ya limpio y partido en párrafos para el lector (1.37.0).
 *
 * Limpiarlo (menús de la web, titular repetido) recorre el artículo línea a línea, y el lector lo hacía
 * en el hilo de la interfaz cada vez que se repintaba. Ahora se prepara una vez, fuera de ese hilo, al
 * pedir el artículo entero ([warm]), y el lector solo lo recoge ([of]).
 */
internal object ReaderBodies {
    private const val MAX_ENTRIES = 24

    class Body(
        private val source: String,
        private val title: String,
        val markdown: String,
        val blocks: List<String>
    ) {
        /** Párrafos del modo aprender: sin fotos, separados por líneas vacías. */
        val learningParagraphs: List<String> by lazy {
            markdown.split(PARAGRAPH_BREAK).map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("![") }
        }

        fun isFor(article: ArticleEntity): Boolean = source == article.contentMarkdown && title == article.title
    }

    private val PARAGRAPH_BREAK = Regex("""\n{2,}""")

    private val bodies = object : LinkedHashMap<String, Body>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Body>?): Boolean = size > MAX_ENTRIES
    }

    fun of(article: ArticleEntity): Body {
        synchronized(bodies) { bodies[article.id] }?.takeIf { it.isFor(article) }?.let { return it }
        val markdown = stripRepeatedTitle(article.contentMarkdown, article.title)
        val body = Body(article.contentMarkdown, article.title, markdown, ArticleNotesBuilder.blocks(markdown))
        synchronized(bodies) { bodies[article.id] = body }
        return body
    }

    /** Lo deja preparado; se llama desde un hilo de fondo. */
    fun warm(article: ArticleEntity) {
        of(article)
    }
}
