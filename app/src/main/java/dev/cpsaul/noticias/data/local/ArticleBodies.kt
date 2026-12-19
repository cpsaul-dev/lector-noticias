package dev.cpsaul.noticias.data.local

/**
 * 1.26.0: las listas cargan el cuerpo de cada artículo recortado (ver [NewsDao.observeArticleList]).
 * Aquí se apunta cuánto mide entero cada cuerpo recortado, para saber si un [ArticleEntity] trae el
 * texto completo y para calcular los minutos de lectura sin leerlo.
 */
object ArticleBodies {
    /** Caracteres del cuerpo que trae cada fila de las listas (el mismo número que en la consulta). */
    const val LIST_CHARS = 2_000

    @Volatile
    private var fullLengths: Map<String, Int> = emptyMap()

    /** Apunta los largos de la última carga y devuelve los artículos. */
    fun record(rows: List<ArticleListRow>): List<ArticleEntity> {
        fullLengths = rows.asSequence()
            .filter { it.bodyLength > LIST_CHARS }
            .associate { it.article.id to it.bodyLength }
        return rows.map { it.article }
    }

    /** true si el artículo viene de una lista y su cuerpo está recortado. */
    fun isPartial(article: ArticleEntity): Boolean {
        val full = fullLengths[article.id] ?: return false
        val body = article.contentMarkdown
        return body.codePointCount(0, body.length) < full
    }

    /** Largo del cuerpo entero (en caracteres), aunque el artículo lo traiga recortado. */
    fun fullLength(article: ArticleEntity): Int =
        if (isPartial(article)) fullLengths[article.id] ?: article.contentMarkdown.length else article.contentMarkdown.length

    /**
     * Proporción entre el cuerpo entero y el que trae el artículo (1 si está entero). Sirve para
     * estimar los minutos de lectura de una tarjeta sin leer el texto completo.
     */
    fun lengthFactor(article: ArticleEntity): Float {
        if (!isPartial(article)) return 1f
        val body = article.contentMarkdown
        val shown = body.codePointCount(0, body.length).coerceAtLeast(1)
        return (fullLengths[article.id] ?: shown).toFloat() / shown
    }

    /** Solo para pruebas. */
    internal fun reset() {
        fullLengths = emptyMap()
    }
}
