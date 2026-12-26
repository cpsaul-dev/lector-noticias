package dev.cpsaul.noticias.learning.engine

/**
 * Qué suena al acabar un artículo (2.1.0). Primero, lo que pusiste en la cola; cuando se vacía, y con
 * «Lectura continua» (1.21.0), sigue la lista desde la que empezaste a escuchar (Portada, una categoría,
 * guardados o una búsqueda), en su orden. Sin nada más, se para.
 */
object ListenQueue {
    /** El siguiente y cómo queda la cola. */
    data class Step(val articleId: String, val queue: List<String>, val fromQueue: Boolean)

    /**
     * @param anchor artículo de [list] por el que ibas: lo que suena desde la cola no mueve ese sitio.
     * @param alreadyPlayed lo que ya sonó desde la cola: no se repite al volver a la lista.
     * @param exists falso si el artículo ya no está (se borró): se salta.
     */
    fun next(
        queue: List<String>,
        list: List<String>,
        anchor: String?,
        continuous: Boolean,
        alreadyPlayed: Set<String> = emptySet(),
        exists: (String) -> Boolean = { true }
    ): Step? {
        val queued = queue.indexOfFirst(exists)
        if (queued >= 0) return Step(queue[queued], queue.drop(queued + 1), fromQueue = true)
        val at = list.indexOf(anchor)
        if (!continuous || at < 0) return null
        return list.drop(at + 1)
            .firstOrNull { it != anchor && it !in alreadyPlayed && exists(it) }
            ?.let { Step(it, emptyList(), fromQueue = false) }
    }

    /** Lo pone al final, o lo quita si ya estaba. */
    fun toggle(queue: List<String>, id: String): List<String> = if (id in queue) queue - id else queue + id

    /** Lo adelanta un puesto. */
    fun moveUp(queue: List<String>, id: String): List<String> {
        val at = queue.indexOf(id)
        if (at <= 0) return queue
        return queue.toMutableList().apply { add(at - 1, removeAt(at)) }
    }
}
