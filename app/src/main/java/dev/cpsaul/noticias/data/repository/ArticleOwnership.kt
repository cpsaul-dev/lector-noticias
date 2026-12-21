package dev.cpsaul.noticias.data.repository

import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * Cada artículo pertenece a una sola fuente, y así las categorías son estancas.
 *
 * El id de un artículo sale del guid o del enlace de la noticia, no de la fuente. Antes, si dos
 * fuentes traían la misma noticia, la segunda sobrescribía `feed_id` (al sincronizar en paralelo)
 * y la noticia se pasaba a la categoría de la otra fuente. Ahora el primero que la guarda se
 * queda el id de siempre; las demás fuentes la guardan con un id propio, `<feedId>~<id>`.
 */
object ArticleOwnership {
    private const val SEPARATOR = "~"

    fun scopedId(feedId: String, itemId: String): String = "$feedId$SEPARATOR$itemId"

    /** Ids (tal como los da el feed) que [feedId] ya tiene guardados. */
    fun knownItemIds(feedId: String, owners: Map<String, String>): Set<String> {
        val prefix = "$feedId$SEPARATOR"
        return owners.asSequence()
            .filter { it.value == feedId }
            .map { it.key.removePrefix(prefix) }
            .toSet()
    }

    /** El id con que [feedId] guardó la entrada [itemId] del feed, o null si no la tiene. */
    fun storedId(feedId: String, itemId: String, owners: Map<String, String>): String? = when {
        owners[itemId] == feedId -> itemId
        owners[scopedId(feedId, itemId)] == feedId -> scopedId(feedId, itemId)
        else -> null
    }

    /**
     * Da a cada artículo nuevo un id que no pisa el de otra fuente y apunta su dueño en [owners].
     * Los repetidos de la misma fuente se descartan.
     */
    fun claim(articles: List<ArticleEntity>, owners: MutableMap<String, String>): List<ArticleEntity> =
        articles.mapNotNull { article ->
            val id = when (owners[article.id]) {
                null -> article.id
                article.feedId -> return@mapNotNull null
                else -> scopedId(article.feedId, article.id)
            }
            if (owners.containsKey(id)) return@mapNotNull null
            owners[id] = article.feedId
            if (id == article.id) article else article.copy(id = id)
        }
}
