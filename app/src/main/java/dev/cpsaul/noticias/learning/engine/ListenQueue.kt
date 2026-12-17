package dev.cpsaul.noticias.learning.engine

/**
 * «Lectura continua» (1.15.0): al acabar de escuchar un artículo, cuál suena después.
 * La cola es la lista que recorres en el lector (Portada, una categoría, guardados o una búsqueda),
 * en su orden. Sin siguiente (era el último o ya no está en la lista) se para.
 */
object ListenQueue {
    fun next(queue: List<String>, current: String): String? {
        val at = queue.indexOf(current)
        if (at < 0) return null
        return queue.getOrNull(at + 1)?.takeIf { it != current }
    }
}
