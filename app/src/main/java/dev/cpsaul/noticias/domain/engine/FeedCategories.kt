package dev.cpsaul.noticias.domain.engine

import java.util.Locale

/**
 * Categorías de las fuentes. Una categoría es solo el nombre guardado en cada fuente
 * (`feeds.category`), así que es estanca por construcción: muestra los artículos de las
 * fuentes que tienen ese nombre y de ninguna otra. El orden lo elige el usuario y se guarda
 * aparte (AppPreferences); las que no están en él van al final, por orden alfabético.
 */
object FeedCategories {
    /** Categoría de las fuentes sin categoría y de las que se quitan de una. */
    const val DEFAULT = "General"

    private val spaces = Regex("""\s+""")

    fun clean(raw: String): String = raw.trim().replace(spaces, " ")

    /**
     * Nombre final para [raw]: limpio, «General» si está vacío y, si ya existe una categoría
     * que solo cambia en mayúsculas, la existente (así «austria» no crea una segunda Austria).
     */
    fun resolve(raw: String, existing: Collection<String>): String {
        val c = clean(raw).ifBlank { DEFAULT }
        return existing.firstOrNull { it.equals(c, ignoreCase = true) } ?: c
    }

    fun ordered(categories: Collection<String>, order: List<String>): List<String> {
        val position = order.withIndex().associate { (i, name) -> name to i }
        return categories.distinct().sortedWith(
            compareBy<String> { position[it] ?: Int.MAX_VALUE }
                .thenBy { it.lowercase(Locale.ROOT) }
        )
    }

    /** Orden nuevo tras mover [name] [delta] puestos (−1 sube, +1 baja) en la lista visible. */
    fun moved(visible: List<String>, name: String, delta: Int): List<String> {
        val from = visible.indexOf(name)
        if (from < 0) return visible
        val to = (from + delta).coerceIn(0, visible.lastIndex)
        if (to == from) return visible
        return visible.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** El orden guardado con [old] cambiado por [new] (si [new] ya estaba, queda en su sitio). */
    fun renamed(order: List<String>, old: String, new: String): List<String> =
        if (new in order) order.filterNot { it == old } else order.map { if (it == old) new else it }
}
