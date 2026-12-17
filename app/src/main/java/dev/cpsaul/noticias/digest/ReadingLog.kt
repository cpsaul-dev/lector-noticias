package dev.cpsaul.noticias.digest

import android.content.Context
import java.io.File

/**
 * Registro local de lo que lees (1.17.0), para el informe semanal: el artículo y su fuente, con la
 * hora. Solo en este móvil, 60 días. La tabla de artículos no guarda cuándo se leyó cada uno.
 */
object ReadingLog {
    private const val FILE = "lectura/registro.tsv"
    private const val PRUNE_EVERY = 200
    private val lock = Any()
    private var appendsSincePrune = 0

    fun record(context: Context, articleId: String, feedId: String, now: Long = System.currentTimeMillis()) {
        runCatching {
            synchronized(lock) {
                val file = file(context)
                file.parentFile?.mkdirs()
                file.appendText(ReadingLogFormat.line(ReadEntry(now, articleId, feedId)) + "\n")
                if (++appendsSincePrune >= PRUNE_EVERY) {
                    appendsSincePrune = 0
                    val kept = ReadingLogFormat.pruned(ReadingLogFormat.parse(file.readText()), now)
                    file.writeText(kept.joinToString("") { ReadingLogFormat.line(it) + "\n" })
                }
            }
        }
    }

    fun read(context: Context): List<ReadEntry> = runCatching {
        synchronized(lock) { file(context).takeIf { it.isFile }?.readText() }?.let(ReadingLogFormat::parse)
    }.getOrNull().orEmpty()

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)
}
