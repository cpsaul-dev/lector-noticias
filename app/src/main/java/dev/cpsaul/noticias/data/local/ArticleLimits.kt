package dev.cpsaul.noticias.data.local

import android.database.sqlite.SQLiteBlobTooBigException
import kotlinx.coroutines.CancellationException

/**
 * 1.13.5: topes de tamaño de cada texto de un artículo. Con ellos una fila nunca pasa de unos
 * 300 kB (75.000 caracteres de 4 bytes como mucho), muy por debajo de la ventana de 2 MB del
 * cursor de Android: una fila mayor cerraba la app al leer la tabla
 * («Couldn't read row 166, col 0 from CursorWindow», informe de la 1.13.2).
 */
object ArticleLimits {
    const val MAX_TITLE = 1_000
    const val MAX_AUTHOR = 300
    /** Igual que [dev.cpsaul.noticias.data.remote.FeedNetworkFetcher.MAX_MARKDOWN_CHARS]. */
    const val MAX_CONTENT = 40_000
    const val MAX_SUMMARY = 20_000
    const val MAX_URL = 4_000

    /** El artículo con cada texto dentro de su tope, antes de guardarlo. */
    fun capped(article: ArticleEntity): ArticleEntity {
        val imageUrl = article.imageUrl?.takeUnless { it.length > MAX_URL || it.startsWith("data:", ignoreCase = true) }
        val imagePath = article.imageLocalPath?.takeUnless { it.length > MAX_URL }
        if (article.title.length <= MAX_TITLE &&
            (article.rewrittenTitle?.length ?: 0) <= MAX_TITLE &&
            (article.author?.length ?: 0) <= MAX_AUTHOR &&
            article.contentMarkdown.length <= MAX_CONTENT &&
            (article.summary?.length ?: 0) <= MAX_SUMMARY &&
            (article.summaryOrigin?.length ?: 0) <= MAX_AUTHOR &&
            article.url.length <= MAX_URL &&
            imageUrl == article.imageUrl &&
            imagePath == article.imageLocalPath
        ) {
            return article
        }
        return article.copy(
            title = article.title.take(MAX_TITLE),
            rewrittenTitle = article.rewrittenTitle?.take(MAX_TITLE),
            author = article.author?.take(MAX_AUTHOR),
            contentMarkdown = article.contentMarkdown.take(MAX_CONTENT),
            summary = article.summary?.take(MAX_SUMMARY),
            summaryOrigin = article.summaryOrigin?.take(MAX_AUTHOR),
            url = article.url.take(MAX_URL),
            imageUrl = imageUrl,
            imageLocalPath = imagePath
        )
    }

    /** Recorta en la base de datos, sin leerlas, las filas que se pasan de los topes. */
    suspend fun capStoredRows(dao: NewsDao): Int = dao.capOversizedArticleText(
        maxTitle = MAX_TITLE,
        maxAuthor = MAX_AUTHOR,
        maxContent = MAX_CONTENT,
        maxSummary = MAX_SUMMARY,
        maxUrl = MAX_URL
    )

    /**
     * Fallo al leer una fila del cursor: fila demasiado grande para la ventana, o lectura cortada.
     * Se arregla recortando las filas y leyendo otra vez; no debe cerrar la app.
     */
    fun isCursorReadFailure(error: Throwable): Boolean = when (error) {
        is CancellationException -> false
        is SQLiteBlobTooBigException -> true
        is IllegalStateException -> error.message.orEmpty().contains("CursorWindow")
        else -> false
    }
}
