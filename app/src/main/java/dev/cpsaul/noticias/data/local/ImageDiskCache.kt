package dev.cpsaul.noticias.data.local

import java.io.File
import java.security.MessageDigest

/**
 * Caché LRU en disco para imágenes principales de artículos offline (§1 y §6 del Manifiesto).
 */
class ImageDiskCache(
    private val cacheDir: File,
    // 150 MB: con 50 MB se borraban fotos de noticias que seguían en la lista (1.3.2)
    private val maxSizeBytes: Long = 150L * 1024L * 1024L
) {
    private val lock = Any()

    init {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
    }

    /**
     * Fotos que no se borran ni al hacer sitio ni al vaciar la caché: las de los artículos guardados,
     * para leerlos sin conexión con su foto (1.19.0). Rutas absolutas.
     */
    @Volatile
    var pinnedPaths: Set<String> = emptySet()

    fun fileForUrl(url: String): File {
        val hash = sha256(url).take(32)
        return File(cacheDir, "$hash.img")
    }

    fun put(url: String, bytes: ByteArray): String = synchronized(lock) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = fileForUrl(url)
        val tmp = File(cacheDir, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        target.setLastModified(System.currentTimeMillis())
        evictIfNeeded()
        target.absolutePath
    }

    fun get(url: String): File? = synchronized(lock) {
        val file = fileForUrl(url)
        if (!file.exists()) return null
        file.setLastModified(System.currentTimeMillis())
        file
    }

    fun sizeBytes(): Long = synchronized(lock) {
        val files = cacheDir.listFiles() ?: return 0L
        files.filter { it.isFile && !it.name.endsWith(".tmp") }.sumOf { it.length() }
    }

    fun clear() = synchronized(lock) {
        val keep = pinnedPaths
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.absolutePath !in keep) file.delete()
        }
    }

    private fun evictIfNeeded() {
        val files = cacheDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var currentSize = files.sumOf { it.length() }
        val keep = pinnedPaths
        for (file in files) {
            if (currentSize <= maxSizeBytes) break
            if (file.absolutePath in keep) continue
            val len = file.length()
            if (file.delete()) {
                currentSize -= len
            }
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
