package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.remote.ParsedFeedItem

/**
 * Lo que destaca cada medio (1.30.0), sin IA y sin suponer nada.
 *
 * La única señal que dan los feeds de verdad es el orden de las entradas. Casi todos las ordenan
 * por fecha, y entonces el orden no dice nada. Algunos (las «portadas» de El Mundo, BBC Mundo,
 * SPIEGEL, taz, La Vanguardia, Der Standard…) las ordenan como su portada web: lo de arriba es lo
 * que el medio destaca. Medido el 2026-12-21 desde GitHub con `scripts/destaque_feeds.py` y
 * `scripts/portada_vs_feed.py`: en esos feeds el orden coincide con el de la portada web
 * (correlación 0,8–1,0); en los ordenados por fecha, ninguna entrada está fuera de orden.
 *
 * Por eso aquí no se mira qué medio es, sino cada descarga: si las entradas no siguen la fecha
 * (ni la de publicación ni la de actualización), el orden es editorial y cuentan las primeras.
 * Si siguen la fecha, faltan fechas o hay pocas entradas, no hay señal y el medio no suma nada.
 * Ninguna etiqueta del feed («top», «destacado»…) cuenta: no son estables ni comunes.
 */
object FeedProminence {

    /** Con menos entradas con fecha no se puede saber si el orden sigue la fecha. */
    internal const val MIN_DATED_ITEMS = 8

    /**
     * Parte de los pares de entradas en que una más antigua va por encima de una más nueva. Los
     * feeds por fecha dan 0 % (alguno, 2 % por una corrección); los editoriales medidos, 9–48 %.
     */
    internal const val MIN_OUT_OF_ORDER_SHARE = 0.05

    /** Cuántas entradas de arriba cuentan como destacadas. */
    const val TOP_ITEMS = 6

    /**
     * Ids (tal como los da el feed) de las entradas que el medio pone arriba, en su orden, o una
     * lista vacía si el orden de este feed no es editorial.
     */
    fun editorialTop(items: List<ParsedFeedItem>): List<String> {
        val usable = items.filter { it.title.isNotBlank() }
        if (usable.size < MIN_DATED_ITEMS || usable.any { !it.dateKnown }) return emptyList()
        if (outOfOrderShare(usable.map { it.publishedAt }) < MIN_OUT_OF_ORDER_SHARE) return emptyList()
        // Ordenado por la última actualización no es un orden editorial.
        val updated = usable.map { it.updatedAt ?: it.publishedAt }
        if (usable.count { it.updatedAt != null } >= MIN_DATED_ITEMS &&
            outOfOrderShare(updated) < MIN_OUT_OF_ORDER_SHARE
        ) return emptyList()
        return usable.map { it.id }.distinct().take(TOP_ITEMS)
    }

    /** Pares (i arriba, j abajo) en que i es más antigua que j, sobre todos los pares. */
    internal fun outOfOrderShare(dates: List<Long>): Double {
        val n = dates.size
        if (n < 2) return 0.0
        var outOfOrder = 0L
        for (i in 0 until n) for (j in i + 1 until n) if (dates[i] < dates[j]) outOfOrder++
        return outOfOrder.toDouble() / (n.toLong() * (n - 1) / 2).toDouble()
    }

    /**
     * Cuánto sube una historia por estar arriba en un medio, en las unidades de la puntuación de
     * Portada (ms de frescura): la primera, como si fuera una hora más reciente; la 2.ª y la 3.ª,
     * 40 min; de la 4.ª a la 6.ª, 20 min. Es lo mismo que suman dos medios más contando la historia:
     * pesa, pero no tapa una noticia mucho más nueva ni rompe la diversidad de medios.
     */
    fun bonusForRank(rank: Int?): Long = when (rank) {
        null -> 0L
        0 -> 60L * 60_000L
        1, 2 -> 40L * 60_000L
        in 3 until TOP_ITEMS -> 20L * 60_000L
        else -> 0L
    }
}
