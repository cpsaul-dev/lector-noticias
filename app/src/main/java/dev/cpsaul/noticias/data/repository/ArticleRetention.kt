package dev.cpsaul.noticias.data.repository

import dev.cpsaul.noticias.data.local.RetentionRow

/**
 * Qué artículos se quedan en el móvil (1.6.0).
 *
 * Antes se guardaban los 600 más recientes de todas las fuentes juntas. Las recetas (y cualquier
 * fuente con fechas antiguas) perdían siempre contra las noticias del día: se borraban al
 * sincronizar y la siguiente sincronización las volvía a bajar. Ahora:
 * - cada fuente guarda sus [PER_FEED] más recientes, sin competir con las demás;
 * - el total no pasa de [TOTAL]: si hay que recortar, se reparte por turnos (la 1.ª de cada
 *   fuente, luego la 2.ª…), así que ninguna fuente ni categoría se queda vacía por otra;
 * - los guardados nunca se tocan (no llegan aquí).
 */
object ArticleRetention {
    const val PER_FEED = 100
    const val TOTAL = 1_500

    fun idsToDrop(rows: List<RetentionRow>, perFeed: Int = PER_FEED, total: Int = TOTAL): List<String> {
        val ranked = rows.groupBy { it.feedId }.values.flatMap { feedRows ->
            feedRows.sortedWith(compareByDescending<RetentionRow> { it.publishedAt }.thenBy { it.id })
                .mapIndexed { rank, row -> rank to row }
        }
        val (withinFeedCap, overFeedCap) = ranked.partition { it.first < perFeed }
        val keptOrder = withinFeedCap.sortedWith(
            compareBy<Pair<Int, RetentionRow>> { it.first }.thenByDescending { it.second.publishedAt }
        )
        val overTotal = if (keptOrder.size > total) keptOrder.drop(total) else emptyList()
        return (overFeedCap + overTotal).map { it.second.id }
    }
}
