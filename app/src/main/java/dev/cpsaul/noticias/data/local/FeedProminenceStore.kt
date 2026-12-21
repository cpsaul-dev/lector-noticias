package dev.cpsaul.noticias.data.local

import android.content.Context
import dev.cpsaul.noticias.domain.engine.FeedProminence
import java.io.File

/**
 * Lo que cada medio tiene arriba en su última descarga (1.30.0): por fuente, los ids guardados de
 * sus entradas destacadas, en orden, y cuándo se vio. Ver [FeedProminence].
 *
 * Es un archivo de texto pequeño (una línea por fuente), no una tabla: cambia en cada
 * sincronización, no hace falta migrar la base de datos y, si se pierde, solo se pierde el empujón.
 */
class FeedProminenceStore(private val file: File) {

    private data class Entry(val seenAt: Long, val articleIds: List<String>)

    private val lock = Any()
    private var entries: MutableMap<String, Entry>? = null

    /**
     * Apunta lo que [feedId] tiene arriba ahora. Lista vacía = este feed no da señal (se borra la
     * anterior, para que no cuente una portada vieja).
     */
    fun record(feedId: String, articleIds: List<String>, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val map = loaded()
            val before = map[feedId]
            if (articleIds.isEmpty()) {
                if (before == null) return
                map.remove(feedId)
            } else {
                map[feedId] = Entry(now, articleIds.take(FeedProminence.TOP_ITEMS))
            }
            save(map)
        }
    }

    /**
     * Puesto (0 = el primero) de cada artículo que algún medio tiene arriba. No cuentan las
     * portadas vistas hace más de [MAX_AGE_MS]: si la fuente dejó de responder, su orden ya no vale.
     */
    fun ranks(now: Long = System.currentTimeMillis()): Map<String, Int> = synchronized(lock) {
        val out = HashMap<String, Int>()
        loaded().values
            .filter { now - it.seenAt in 0..MAX_AGE_MS }
            .forEach { entry ->
                entry.articleIds.forEachIndexed { rank, id ->
                    val previous = out[id]
                    if (previous == null || rank < previous) out[id] = rank
                }
            }
        out
    }

    private fun loaded(): MutableMap<String, Entry> {
        entries?.let { return it }
        val map = LinkedHashMap<String, Entry>()
        runCatching {
            if (file.exists()) {
                file.readLines().forEach { line ->
                    val parts = line.split('\t')
                    if (parts.size != 3) return@forEach
                    val seenAt = parts[1].toLongOrNull() ?: return@forEach
                    val ids = parts[2].split(',').filter { it.isNotBlank() }
                    if (ids.isNotEmpty()) map[parts[0]] = Entry(seenAt, ids)
                }
            }
        }
        entries = map
        return map
    }

    private fun save(map: Map<String, Entry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(map.entries.joinToString("\n") { (feedId, e) -> "$feedId\t${e.seenAt}\t${e.articleIds.joinToString(",")}" })
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    companion object {
        /** Una portada vista hace más de un día ya no cuenta. */
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000

        @Volatile
        private var instance: FeedProminenceStore? = null

        fun get(context: Context): FeedProminenceStore = instance ?: synchronized(this) {
            instance ?: FeedProminenceStore(File(context.applicationContext.filesDir, "portada_destacados.txt"))
                .also { instance = it }
        }
    }
}
