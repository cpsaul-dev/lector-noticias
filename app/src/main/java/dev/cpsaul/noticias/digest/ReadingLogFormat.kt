package dev.cpsaul.noticias.digest

/** Formato del registro de lectura: una línea por artículo abierto, «ms␉id␉fuente». */
object ReadingLogFormat {
    const val KEEP_MS = 60L * 24 * 60 * 60 * 1000

    fun line(entry: ReadEntry): String =
        "${entry.atMillis}\t${entry.articleId.clean()}\t${entry.feedId.clean()}"

    fun parse(text: String): List<ReadEntry> = text.lineSequence().mapNotNull { raw ->
        val parts = raw.split('\t')
        if (parts.size < 3) return@mapNotNull null
        val at = parts[0].toLongOrNull() ?: return@mapNotNull null
        ReadEntry(at, parts[1], parts[2])
    }.toList()

    /** Lo que se queda al reescribir el registro: los últimos 60 días. */
    fun pruned(entries: List<ReadEntry>, now: Long): List<ReadEntry> = entries.filter { it.atMillis >= now - KEEP_MS }

    private fun String.clean() = replace('\t', ' ').replace('\n', ' ')
}
